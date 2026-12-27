package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.safePainterResource
import com.example.ui.theme.*

@Composable
fun LoginGateScreen(
    message: String,
    isLoading: Boolean,
    authStatusText: String,
    onGoogleSignIn: () -> Unit,
    onFacebookSignIn: () -> Unit,
    onContinueAsGuest: () -> Unit
) {
    BackHandler(enabled = true) { }
    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF1B1020), ObsidianDark, Color(0xFF070709)))
        ).padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(34.dp),
                color = ObsidianCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
                modifier = Modifier.size(136.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = safePainterResource(id = R.drawable.ic_launcher),
                        contentDescription = "AniKuroi mascot",
                        modifier = Modifier.size(112.dp)
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            Text("YOUR NEXT WATCH STARTS HERE", color = AccentLime, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(10.dp))
            Text("Enter the AniKuroi universe", color = TextPrimary, fontSize = 29.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(9.dp))
            Text("One dark home for anime, movies and series.", color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(30.dp))
            Button(
                onClick = onGoogleSignIn,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(17.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPink, contentColor = Color(0xFF210B16))
            ) {
                if (isLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Color(0xFF210B16), strokeWidth = 2.dp)
                else Text("G", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(12.dp))
                Text("Continue with Google", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onFacebookSignIn,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(17.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
            ) {
                Text("f", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF8DB8FF))
                Spacer(Modifier.width(12.dp))
                Text("Continue with Facebook", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
            TextButton(onClick = onContinueAsGuest, enabled = !isLoading) {
                Text("Explore as guest", color = AccentLime, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Filled.ArrowForward, contentDescription = null, tint = AccentLime, modifier = Modifier.size(16.dp))
            }
            if (message.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(message, color = Color(0xFFFF8CB9), fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(6.dp))
                Text(authStatusText.ifBlank { "Sign-in is optional. Guest access is available." }, color = TextSecondary, fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }
    }
}
