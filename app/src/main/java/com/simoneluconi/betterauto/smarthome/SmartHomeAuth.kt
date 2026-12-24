package com.simoneluconi.betterauto.smarthome

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.MainActivity
import com.simoneluconi.betterauto.spotify.SpotifyAuth

/** OAuth sign-in helper for opening Spotify PKCE login inside a browser Custom Tab. */
object SmartHomeAuth {
    const val SCHEME = "betterauto"
    const val HOST = "auth"

    fun openSignIn(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}

/** Handles the OAuth redirect (`betterauto://auth/spotify?...`) back into SpotifyAuto. */
class SignInActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val providerId = uri?.pathSegments?.firstOrNull()
        val params = uri?.queryParameterNames?.associateWith { uri.getQueryParameter(it).orEmpty() }.orEmpty()
        if (providerId == "spotify") {
            SpotifyAuth.onSignInAnswer(this, params)
        } else {
            EventLog.log("Auth: sign-in answer for an unknown service, ignored")
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
