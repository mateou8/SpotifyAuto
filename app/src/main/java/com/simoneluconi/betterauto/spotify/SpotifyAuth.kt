package com.simoneluconi.betterauto.spotify

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.smarthome.SecretStore
import com.simoneluconi.betterauto.smarthome.SmartHomeAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Spotify OAuth 2.0 Authorization Code Flow with PKCE.
 * Stores client ID and tokens encrypted via Android Keystore ([SecretStore]).
 * Redirect URI registered in Spotify Developer Dashboard: `betterauto://auth/spotify`
 */
object SpotifyAuth {
    const val REDIRECT_URI = "betterauto://auth/spotify"
    private const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
    private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
    private const val ME_URL = "https://api.spotify.com/v1/me"

    private const val SCOPES = "user-read-playback-state user-modify-playback-state " +
        "user-read-currently-playing playlist-read-private playlist-read-collaborative " +
        "user-library-read user-library-modify"

    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_EXPIRES_AT = "expires_at"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_USER_IMAGE_URL = "user_image_url"
    private const val KEY_PKCE_VERIFIER = "pkce_verifier"
    private const val KEY_PKCE_STATE = "pkce_state"

    private val _state = MutableStateFlow(SpotifyAuthState())
    val state: StateFlow<SpotifyAuthState> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenMutex = Mutex()
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var store: SecretStore? = null

    @Volatile
    private var cachedAvatarUrl: String? = null

    @Volatile
    private var cachedAvatarBitmap: ImageBitmap? = null

    fun init(context: Context) {
        val s = store ?: SecretStore(context.applicationContext, "spotify").also { store = it }
        val clientId = s.get(KEY_CLIENT_ID).orEmpty()
        val refresh = s.get(KEY_REFRESH_TOKEN)
        val access = s.get(KEY_ACCESS_TOKEN)
        val user = s.get(KEY_USER_NAME)
        val userImg = s.get(KEY_USER_IMAGE_URL)
        _state.value = SpotifyAuthState(
            clientId = clientId,
            signedIn = !refresh.isNullOrBlank() || !access.isNullOrBlank(),
            userName = user,
            userImageUrl = userImg,
        )
    }

    /** Refreshes the user's Spotify profile name & avatar URL if signed in and not yet fetched. */
    fun ensureProfileLoaded(context: Context) {
        init(context)
        val cur = _state.value
        if (!cur.signedIn || (!cur.userName.isNullOrBlank() && !cur.userImageUrl.isNullOrBlank())) return
        val appCtx = context.applicationContext
        scope.launch {
            val token = validAccessToken(appCtx) ?: return@launch
            fetchProfile(token)
        }
    }

    /** Downloads and caches the user's Spotify profile avatar image. */
    suspend fun loadAvatarBitmap(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        if (url == cachedAvatarUrl && cachedAvatarBitmap != null) return cachedAvatarBitmap
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).build()
                http.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body?.bytes() ?: return@use null
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    if (bmp != null) {
                        cachedAvatarUrl = url
                        cachedAvatarBitmap = bmp
                    }
                    bmp
                }
            }.getOrNull()
        }
    }

    fun setClientId(context: Context, clientId: String) {
        init(context)
        val clean = clientId.trim()
        store?.put(KEY_CLIENT_ID, clean.ifEmpty { null })
        _state.value = _state.value.copy(clientId = clean, error = null)
    }

    fun startSignIn(context: Context) {
        init(context)
        val clientId = _state.value.clientId.trim()
        if (clientId.isEmpty()) {
            _state.value = _state.value.copy(error = "Enter your Spotify Client ID first")
            return
        }
        val verifier = randomBase64Url(64)
        val challenge = sha256Base64Url(verifier)
        val stateToken = randomBase64Url(24)
        store?.put(KEY_PKCE_VERIFIER, verifier)
        store?.put(KEY_PKCE_STATE, stateToken)
        _state.value = _state.value.copy(busy = true, error = null)

        val authUri = Uri.parse(AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", stateToken)
            .appendQueryParameter("scope", SCOPES)
            .build()
        SmartHomeAuth.openSignIn(context, authUri.toString())
    }

    fun onSignInAnswer(context: Context, params: Map<String, String>) {
        init(context)
        val err = params["error"]
        if (!err.isNullOrBlank()) {
            EventLog.log("Spotify auth: cancelled/failed ($err)")
            _state.value = _state.value.copy(busy = false, error = "Spotify sign-in failed: $err")
            return
        }
        val code = params["code"]
        val returnedState = params["state"]
        val expectedState = store?.get(KEY_PKCE_STATE)
        val verifier = store?.get(KEY_PKCE_VERIFIER)
        val clientId = store?.get(KEY_CLIENT_ID)
        store?.put(KEY_PKCE_STATE, null)
        store?.put(KEY_PKCE_VERIFIER, null)

        if (code.isNullOrBlank() || verifier.isNullOrBlank() || clientId.isNullOrBlank() || returnedState != expectedState) {
            EventLog.log("Spotify auth: invalid callback state or missing code")
            _state.value = _state.value.copy(busy = false, error = "Sign-in response was invalid, please try again")
            return
        }

        _state.value = _state.value.copy(busy = true, error = null)
        scope.launch {
            val ok = exchangeCode(clientId, code, verifier)
            if (ok) {
                store?.get(KEY_ACCESS_TOKEN)?.let { fetchProfile(it) }
                SpotifyRepository.onSignedIn(context)
            }
        }
    }

    fun signOut(context: Context) {
        init(context)
        store?.put(KEY_ACCESS_TOKEN, null)
        store?.put(KEY_REFRESH_TOKEN, null)
        store?.put(KEY_EXPIRES_AT, null)
        store?.put(KEY_USER_NAME, null)
        store?.put(KEY_USER_IMAGE_URL, null)
        cachedAvatarUrl = null
        cachedAvatarBitmap = null
        _state.value = _state.value.copy(signedIn = false, userName = null, userImageUrl = null, busy = false, error = null)
        SpotifyRepository.onSignedOut()
    }

    suspend fun validAccessToken(context: Context): String? = tokenMutex.withLock {
        init(context)
        val s = store ?: return null
        val access = s.get(KEY_ACCESS_TOKEN)
        val expiresAt = s.get(KEY_EXPIRES_AT)?.toLongOrNull() ?: 0L
        if (!access.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return access
        }
        val refresh = s.get(KEY_REFRESH_TOKEN)
        val clientId = s.get(KEY_CLIENT_ID)
        if (refresh.isNullOrBlank() || clientId.isNullOrBlank()) {
            return access?.takeIf { it.isNotBlank() }
        }
        return refreshToken(clientId, refresh)
    }

    /** Forces a token refresh (used when Spotify returns HTTP 401 before local expiry). */
    suspend fun forceRefreshAccessToken(context: Context): String? = tokenMutex.withLock {
        init(context)
        val s = store ?: return null
        val refresh = s.get(KEY_REFRESH_TOKEN)
        val clientId = s.get(KEY_CLIENT_ID)
        if (refresh.isNullOrBlank() || clientId.isNullOrBlank()) return null
        return refreshToken(clientId, refresh)
    }

    private suspend fun exchangeCode(clientId: String, code: String, verifier: String): Boolean = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", verifier)
            .build()
        val request = Request.Builder().url(TOKEN_URL).post(body).build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    EventLog.log("Spotify auth: token exchange HTTP ${resp.code}: $text")
                    _state.value = _state.value.copy(busy = false, error = "Token exchange failed (${resp.code})")
                    return@use false
                }
                saveTokenJson(JSONObject(text))
                EventLog.log("Spotify auth: signed in successfully")
                _state.value = _state.value.copy(signedIn = true, busy = false, error = null)
                true
            }
        }.onFailure {
            EventLog.log("Spotify auth: token exchange error: ${it.message}")
            _state.value = _state.value.copy(busy = false, error = it.message ?: "Network error")
        }.getOrDefault(false)
    }

    private suspend fun refreshToken(clientId: String, refreshToken: String): String? = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .build()
        val request = Request.Builder().url(TOKEN_URL).post(body).build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    EventLog.log("Spotify auth: refresh failed HTTP ${resp.code}: $text")
                    if (resp.code == 400 && text.contains("invalid_grant", ignoreCase = true)) {
                        store?.put(KEY_ACCESS_TOKEN, null)
                        store?.put(KEY_REFRESH_TOKEN, null)
                        _state.value = _state.value.copy(signedIn = false, error = "Session expired, please sign in again")
                    }
                    return@use null
                }
                val json = JSONObject(text)
                saveTokenJson(json)
                json.optString("access_token").ifBlank { null }
            }
        }.onFailure { EventLog.log("Spotify auth: refresh error: ${it.message}") }.getOrNull()
    }

    private fun saveTokenJson(json: JSONObject) {
        val s = store ?: return
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        val expiresIn = json.optLong("expires_in", 3600L)
        if (access.isNotBlank()) s.put(KEY_ACCESS_TOKEN, access)
        if (refresh.isNotBlank()) s.put(KEY_REFRESH_TOKEN, refresh)
        s.put(KEY_EXPIRES_AT, (System.currentTimeMillis() + expiresIn * 1000L).toString())
    }

    private suspend fun fetchProfile(token: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(ME_URL).header("Authorization", "Bearer $token").build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val json = JSONObject(resp.body?.string() ?: return@use)
                val name = json.optString("display_name").ifBlank { json.optString("id") }
                val images = json.optJSONArray("images")
                var imageUrl: String? = null
                if (images != null) {
                    for (i in 0 until images.length()) {
                        val candidate = images.optJSONObject(i)?.optString("url")?.takeIf { it.isNotBlank() }
                        if (candidate != null) {
                            imageUrl = candidate
                            break
                        }
                    }
                }
                if (name.isNotBlank()) store?.put(KEY_USER_NAME, name)
                if (!imageUrl.isNullOrBlank()) store?.put(KEY_USER_IMAGE_URL, imageUrl)
                _state.value = _state.value.copy(
                    userName = name.ifBlank { _state.value.userName },
                    userImageUrl = imageUrl ?: _state.value.userImageUrl,
                )
            }
        }
    }

    private fun randomBase64Url(bytes: Int): String {
        val buf = ByteArray(bytes)
        SecureRandom().nextBytes(buf)
        return Base64.encodeToString(buf, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}
