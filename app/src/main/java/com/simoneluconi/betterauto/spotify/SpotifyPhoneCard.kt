package com.simoneluconi.betterauto.spotify

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.PillButton
import com.simoneluconi.betterauto.copy
import com.simoneluconi.betterauto.ui.CarIcon
import com.simoneluconi.betterauto.ui.CarIcons
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import com.simoneluconi.betterauto.ui.theme.WarningAmber

private val SpotifyGreen = Color(0xFF1DB954)

/**
 * Phone-app setup card for linking Spotify via OAuth PKCE.
 * Unlocks Next Playing, Playlist Browsing, Queue Editing, and Like toggle on the car screen.
 */
@Composable
fun SpotifyPhoneCard() {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    LaunchedEffect(Unit) { SpotifyAuth.ensureProfileLoaded(context) }
    val state by SpotifyAuth.state.collectAsStateWithLifecycle()
    val avatar by produceState<ImageBitmap?>(null, state.signedIn, state.userImageUrl) {
        value = if (state.signedIn) SpotifyAuth.loadAvatarBitmap(state.userImageUrl) else null
    }
    var clientIdInput by remember(state.clientId) { mutableStateOf(state.clientId) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (state.signedIn) SpotifyGreen else colors.surface2, CircleShape)
                    .then(
                        if (state.signedIn && avatar != null) Modifier.border(2.dp, SpotifyGreen, CircleShape)
                        else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val pic = avatar
                if (state.signedIn && pic != null) {
                    Image(
                        bitmap = pic,
                        contentDescription = state.userName ?: "Spotify profile",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CarIcon(CarIcons.Music, if (state.signedIn) Color.White else colors.text2, Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CarLabel("Spotify Account", 18.sp, colors.text, weight = FontWeight.Bold)
                CarLabel(
                    when {
                        state.signedIn -> "Connected${state.userName?.let { " as $it" }.orEmpty()}"
                        state.busy -> "Signing in…"
                        else -> "Connect for playlists, Next Playing & queue editing"
                    },
                    15.sp,
                    colors.text2,
                    maxLines = 2,
                )
            }
        }

        if (state.signedIn) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Sign out", primary = false) { SpotifyAuth.signOut(context) }
            }
        } else {
            CarLabel(
                "1. Create a free app at developer.spotify.com\n" +
                    "2. Add this Redirect URI in your Spotify app settings:\n" +
                    "3. Paste your Client ID below and sign in.",
                14.sp,
                colors.text2,
                maxLines = 5,
                lineHeight = 20.sp,
            )
            // Redirect URI copy row
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2)
                    .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CarLabel(
                    SpotifyAuth.REDIRECT_URI,
                    13.sp,
                    colors.text,
                    Modifier.weight(1f),
                    weight = FontWeight.Bold,
                )
                PillButton("Copy", primary = false) { copy(context, SpotifyAuth.REDIRECT_URI) }
            }

            // Client ID input
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                if (clientIdInput.isEmpty()) {
                    CarLabel("Paste Spotify Client ID", 15.sp, colors.text2)
                }
                BasicTextField(
                    value = clientIdInput,
                    onValueChange = {
                        clientIdInput = it
                        SpotifyAuth.setClientId(context, it)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colors.text,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                    cursorBrush = SolidColor(colors.focus),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.error?.let { err ->
                CarLabel(err, 14.sp, WarningAmber, weight = FontWeight.Bold, maxLines = 3)
            }

            PillButton(
                label = if (state.busy) "Opening Spotify…" else "Sign in with Spotify",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SpotifyAuth.setClientId(context, clientIdInput)
                SpotifyAuth.startSignIn(context)
            }
        }
    }
}
