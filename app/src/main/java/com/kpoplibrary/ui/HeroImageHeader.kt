package com.kpoplibrary.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

@Composable
fun HeroImageHeader(
    images: List<String>,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    if (images.isEmpty()) return

    val context = LocalContext.current
    val hapticEnabled = LocalHapticEnabled.current
    val hapticIntensity = LocalHapticIntensity.current

    var currentIndex by rememberSaveable(images) { mutableIntStateOf(0) }
    val safeIndex = currentIndex.coerceIn(0, images.size - 1)
    var isExpanded by remember { mutableStateOf(false) }

    // Auto-collapse after 3.5 seconds of inactivity
    LaunchedEffect(isExpanded, safeIndex) {
        if (isExpanded) {
            delay(3500)
            isExpanded = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clickable {
                if (isExpanded) {
                    isExpanded = false
                } else if (images.size > 1) {
                    AppHaptics.click(context, intensity = hapticIntensity, enabled = hapticEnabled)
                    currentIndex = (safeIndex + 1) % images.size
                }
            }
    ) {
        // 1. Main Hero Image
        AsyncImage(
            model = images[safeIndex],
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Pure Black Gradient Scrim (Bottom fade into Wear OS AMOLED black)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1.0f to Color.Black
                        )
                    )
                )
        )

        // 3. Multi-image switcher (only displayed when there are 2+ photos)
        if (images.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = 16.dp)
            ) {
                // Collapsed state: Frosted-glass dot badge
                AnimatedVisibility(
                    visible = !isExpanded,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                AppHaptics.click(context, intensity = hapticIntensity, enabled = hapticEnabled)
                                isExpanded = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${safeIndex + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = Color.White
                        )
                    }
                }

                // Expanded state: Horizontal thumbnail dock
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn() + expandHorizontally(
                        expandFrom = Alignment.End,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    ),
                    exit = fadeOut() + shrinkHorizontally(
                        shrinkTowards = Alignment.End,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        images.forEachIndexed { index, imgUrl ->
                            val isSelected = index == safeIndex
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        if (index != safeIndex) {
                                            AppHaptics.click(context, intensity = hapticIntensity, enabled = hapticEnabled)
                                            currentIndex = index
                                        }
                                        isExpanded = false
                                    }
                            ) {
                                AsyncImage(
                                    model = imgUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
