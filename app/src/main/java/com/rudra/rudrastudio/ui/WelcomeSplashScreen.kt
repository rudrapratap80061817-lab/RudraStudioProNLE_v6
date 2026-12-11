package com.rudra.rudrastudio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudra.rudrastudio.R
import kotlinx.coroutines.delay

@Composable
fun WelcomeSplashScreen(onFinished: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        started = true
        delay(1750L)
        exiting = true
        delay(320L)
        onFinished()
    }

    val logoScale by animateFloatAsState(
        targetValue = if (started) 1f else 0.55f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow),
        label = "logoScale"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (exiting) 0f else if (started) 1f else 0f,
        animationSpec = tween(durationMillis = if (exiting) 280 else 520, easing = FastOutSlowInEasing),
        label = "contentAlpha"
    )
    val textSlideY by animateDpAsState(
        targetValue = if (started) 0.dp else 22.dp,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "textSlide"
    )
    val barProgress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 1200, delayMillis = 220, easing = FastOutSlowInEasing),
        label = "barProgress"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF07090E), Color(0xFF0D1220), Color(0xFF07090E))
                )
            )
            .clickable { onFinished() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .alpha(contentAlpha)
                .padding(horizontal = 32.dp)
        ) {
            Box(
                modifier = Modifier
                    .scale(logoScale)
                    .size(116.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(SelectionGold, TrackActiveBlue, SelectionGold)),
                        shape = RoundedCornerShape(28.dp)
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_studio_logo),
                    contentDescription = "Rudra Studio Logo",
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(26.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset(y = textSlideY)
            ) {
                Text(
                    text = "W E L C O M E   T O",
                    color = Color(0xFFA8B3CF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 4.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "RUDRA STUDIO",
                    style = TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFDE047), Color(0xFFF5C518), Color(0xFF60A5FA))
                        ),
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 3.sp,
                        fontFamily = FontFamily.SansSerif
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .width((170f * barProgress).dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, SelectionGold, TrackActiveBlue, Color.Transparent)
                            )
                        )
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Craft Every Frame  •  Pro 60fps NLE",
                    color = Color(0xFFD6DEEE),
                    fontSize = 12.5.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.2.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
