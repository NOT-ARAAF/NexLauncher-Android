package com.nexlauncher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class DeviceCodeInfo(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val interval: Int,
    val expiresIn: Int,
    val message: String
)

data class AuthProgress(val busy: Boolean, val message: String = "")

/**
 * Account handling. Microsoft sign-in uses the official OAuth 2.0 device-code flow,
 * so no password ever reaches the launcher: the user authorises on microsoft.com and
 * only short-lived tokens are stored (in app-private preferences).
 */
class AccountManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs = context.getSharedPreferences("nex_accounts", Context.MODE_PRIVATE)

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts

    private val _active = MutableStateFlow<Account?>(null)
    val active: StateFlow<Account?> = _active

    private val _progress = MutableStateFlow(AuthProgress(false))
    val progress: StateFlow<AuthProgress> = _progress

    init {
        load()
    }

    fun switchTo(id: String) {
        val account = _accounts.value.firstOrNull { it.id == id } ?: return
        _active.value = account
        prefs.edit().putString(KEY_ACTIVE, id).apply()
    }

    fun remove(id: String) {
        _accounts.value = _accounts.value.filterNot { it.id == id }
        if (_active.value?.id == id) {
            _active.value = _accounts.value.firstOrNull()
            prefs.edit().putString(KEY_ACTIVE, _active.value?.id ?: "").apply()
        }
        persist()
    }

    fun createOfflineProfile(username: String): Result<Account> {
        val cleaned = username.trim()
        if (cleaned.length < 3) return Result.failure(IllegalArgumentException("Username must be at least 3 characters"))
        if (cleaned.length > 16) return Result.failure(IllegalArgumentException("Username must be 16 characters or fewer"))
        if (!cleaned.matches(Regex("^[A-Za-z0-9_]+$"))) {
            return Result.failure(IllegalArgumentException("Use only letters, numbers and underscores"))
        }
        if (_accounts.value.any { it.username.equals(cleaned, true) }) {
            return Result.failure(IllegalArgumentException("An account with that name already exists"))
        }
        val offlineUuid = UUID.nameUUIDFromBytes("OfflinePlayer:$cleaned".toByteArray()).toString()
        val account = Account(
            id = "offline:$offlineUuid",
            username = cleaned,
            uuid = offlineUuid,
            type = "offline",
            accessToken = "offline",
            expiresAt = Long.MAX_VALUE
        )
        _accounts.value = _accounts.value + account
        if (_active.value == null) switchTo(account.id)
        persist()
        return Result.success(account)
    }

    suspend fun beginMicrosoftLogin(): Result<DeviceCodeInfo> = withContext(Dispatchers.IO) {
        _progress.value = AuthProgress(true, "Requesting Microsoft sign-in code")
        try {
            val body = Http.postForm(
                DEVICE_CODE_URL,
                mapOf(
                    "client_id" to CLIENT_ID,
                    "scope" to "XboxLive.signin offline_access",
                    "response_type" to "device_code"
                )
            )
            val obj = json.parseToJsonElement(body).jsonObject
            val info = DeviceCodeInfo(
                userCode = obj["user_code"]?.jsonPrimitive?.content ?: "",
                deviceCode = obj["device_code"]?.jsonPrimitive?.content ?: "",
                verificationUri = obj["verification_uri"]?.jsonPrimitive?.content
                    ?: "https://microsoft.com/link",
                interval = obj["interval"]?.jsonPrimitive?.int ?: 5,
                expiresIn = obj["expires_in"]?.jsonPrimitive?.int ?: 900,
                message = obj["message"]?.jsonPrimitive?.content ?: ""
            )
            _progress.value = AuthProgress(false, "Waiting for approval")
            Result.success(info)
        } catch (t: Throwable) {
            _progress.value = AuthProgress(false, "Sign-in unavailable: ${t.message?.take(160)}")
            Result.failure(t)
        }
    }

    /** Polls the token endpoint until the user approves, then completes the Xbox/Minecraft chain. */
    suspend fun awaitMicrosoftLogin(info: DeviceCodeInfo): Result<Account> = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + info.expiresIn * 1000L
        var interval = info.interval.coerceAtLeast(3)
        try {
            while (System.currentTimeMillis() < deadline) {
                delay(interval * 1000L)
                val response = runCatching {
                    Http.postForm(
                        TOKEN_URL,
                        mapOf(
                            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                            "client_id" to CLIENT_ID,
                            "device_code" to info.deviceCode
                        )
                    )
                }
                val body = response.getOrNull()
                if (body == null) {
                    val err = response.exceptionOrNull()
                    if (err is HttpException) {
                        val parsed = runCatching { json.parseToJsonElement(err.message ?: "").jsonObject }.getOrNull()
                        when (parsed?.get("error")?.jsonPrimitive?.content) {
                            "authorization_pending" -> continue
                            "slow_down" -> { interval += 2; continue }
                            "expired_token" -> return@withContext Result.failure(
                                IllegalStateException("The sign-in code expired - please try again")
                            )
                            "authorization_declined" -> return@withContext Result.failure(
                                IllegalStateException("Sign-in was declined")
                            )
                        }
                    }
                    _progress.value = AuthProgress(false, "Waiting for approval")
                    continue
                }
                val tokens = json.parseToJsonElement(body).jsonObject
                val accessToken = tokens["access_token"]?.jsonPrimitive?.content
                    ?: return@withContext Result.failure(IllegalStateException("Microsoft returned no access token"))
                val refreshToken = tokens["refresh_token"]?.jsonPrimitive?.content ?: ""
                val account = completeXboxChain(accessToken, refreshToken)
                _progress.value = AuthProgress(false, "Signed in as ${account.username}")
                return@withContext Result.success(account)
            }
            Result.failure(IllegalStateException("Timed out waiting for Microsoft sign-in"))
        } catch (t: Throwable) {
            _progress.value = AuthProgress(false, "Sign-in failed: ${t.message?.take(160)}")
            Result.failure(t)
        }
    }

    private suspend fun completeXboxChain(msAccessToken: String, msRefreshToken: String): Account {
        // 1. Xbox Live user token
        val xblBody = """
            {"Properties":{"AuthMethod":"RPS","SiteName":"user.auth.xboxlive.com","RpsTicket":"$msAccessToken"},
             "RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"}
        """.trimIndent()
        val xbl = json.parseToJsonElement(Http.postJson(XBL_URL, xblBody)).jsonObject
        val xblToken = xbl["Token"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Xbox authentication failed")

        // 2. XSTS token
        val xstsBody = """
            {"Properties":{"SandboxId":"RETAIL","UserTokens":["$xblToken"]},
             "RelyingParty":"rp://api.minecraftservices.com/","TokenType":"JWT"}
        """.trimIndent()
        val xstsResponse = Http.postJson(XSTS_URL, xstsBody)
        val xsts = json.parseToJsonElement(xstsResponse).jsonObject
        val xstsToken = xsts["Token"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("XSTS authorisation failed")
        val uhs = xsts["DisplayClaims"]?.jsonObject?.get("xui")
            ?.let { it as? kotlinx.serialization.json.JsonArray }
            ?.firstOrNull()?.jsonObject?.get("uhs")?.jsonPrimitive?.content
            ?: throw IllegalStateException("Xbox returned no user hash")

        // 3. Minecraft access token
        val mcBody = """{"identityToken":"XBL3.0 x=$uhs;$xstsToken"}"""
        val mcResponse = Http.postJson(MINECRAFT_LOGIN_URL, mcBody)
        val mc = json.parseToJsonElement(mcResponse).jsonObject
        val mcToken = mc["access_token"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Minecraft services returned no token")
        val expiresIn = mc["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 86400L

        // 4. Profile (also confirms game ownership)
        val profileText = Http.get(
            PROFILE_URL,
            mapOf("Authorization" to "Bearer $mcToken")
        )
        val profile = json.parseToJsonElement(profileText).jsonObject
        val name = profile["name"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("This Microsoft account does not own Minecraft: Java Edition")
        val uuid = profile["id"]?.jsonPrimitive?.content ?: ""
        val skin = profile["skins"]?.let { element ->
            runCatching {
                (element as kotlinx.serialization.json.JsonArray).firstOrNull()
                    ?.jsonObject?.get("url")?.jsonPrimitive?.content
            }.getOrNull()
        }

        val account = Account(
            id = "msa:$uuid",
            username = name,
            uuid = uuid,
            type = "msa",
            accessToken = mcToken,
            refreshToken = msRefreshToken,
            expiresAt = System.currentTimeMillis() + expiresIn * 1000L,
            skinUrl = skin
        )
        _accounts.value = _accounts.value.filterNot { it.id == account.id } + account
        if (_active.value == null || _active.value?.type == "offline") switchTo(account.id)
        persist()
        return account
    }

    /** Refreshes an expired Minecraft token using the stored Microsoft refresh token. */
    suspend fun ensureValidToken(account: Account): Result<Account> = withContext(Dispatchers.IO) {
        if (!account.isMicrosoft) return@withContext Result.success(account)
        if (!account.isExpired) return@withContext Result.success(account)
        if (account.refreshToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Session expired - sign in again"))
        }
        try {
            val tokensBody = Http.postForm(
                TOKEN_URL,
                mapOf(
                    "grant_type" to "refresh_token",
                    "client_id" to CLIENT_ID,
                    "refresh_token" to account.refreshToken,
                    "scope" to "XboxLive.signin offline_access"
                )
            )
            val tokens = json.parseToJsonElement(tokensBody).jsonObject
            val msToken = tokens["access_token"]?.jsonPrimitive?.content
                ?: return@withContext Result.failure(IllegalStateException("Could not refresh Microsoft session"))
            val newRefresh = tokens["refresh_token"]?.jsonPrimitive?.content ?: account.refreshToken
            val refreshed = completeXboxChain(msToken, newRefresh)
            Result.success(refreshed)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun persist() {
        runCatching {
            prefs.edit()
                .putString(KEY_ACCOUNTS, json.encodeToString(ListSerializer(Account.serializer()), _accounts.value))
                .putString(KEY_ACTIVE, _active.value?.id ?: "")
                .apply()
        }
    }

    private fun load() {
        try {
            val raw = prefs.getString(KEY_ACCOUNTS, null)
            if (raw != null) {
                _accounts.value = json.decodeFromString(ListSerializer(Account.serializer()), raw)
            }
            val activeId = prefs.getString(KEY_ACTIVE, null)
            _active.value = _accounts.value.firstOrNull { it.id == activeId } ?: _accounts.value.firstOrNull()
        } catch (t: Throwable) {
            _accounts.value = emptyList()
            _active.value = null
        }
    }

    fun clearProgress() {
        _progress.value = AuthProgress(false)
    }

    companion object {
        // Public client id used by the official Minecraft launcher (device-code flow, no secret).
        const val CLIENT_ID = "00000000402b5328"
        private const val DEVICE_CODE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        private const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
        private const val XBL_URL = "https://user.auth.xboxlive.com/user/authenticate"
        private const val XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize"
        private const val MINECRAFT_LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox"
        private const val PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_ACTIVE = "active_account"
    }
}
