package com.nishan.attendance.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nishan.attendance.ui.theme.NishanColors

@Composable
fun UserAvatar(name: String, pictureUrl: String?, size: Dp = 36.dp) {
    if (!pictureUrl.isNullOrBlank()) {
        AsyncImage(
            model = pictureUrl,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, NishanColors.BorderLight, CircleShape)
        )
    } else {
        val initials = name.trim().split(" ").filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }.ifEmpty { "N" }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(NishanColors.LavenderTint)
        ) {
            Text(
                text = initials,
                color = NishanColors.PrimaryIndigo,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun ConnectionDotPill(isOnline: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isOnline) NishanColors.GreenText else NishanColors.RedText)
        )
        Text(
            text = if (isOnline) "Online" else "Offline",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isOnline) NishanColors.GreenText else NishanColors.RedText
        )
    }
}

@Composable
fun NishanLogoTile(size: Dp = 44.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(NishanColors.PrimaryIndigo)
    ) {
        Text(
            text = "N",
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp
        )
    }
}

@Composable
fun HeroCode128Graphic(modifier: Modifier = Modifier) {
    val widths = listOf(2f, 1f, 3f, 1f, 2f, 2f, 1f, 3f, 1f, 2f, 1f, 1f, 3f, 2f, 1f, 2f, 2f, 1f, 3f, 1f, 2f, 2f, 1f, 2f, 1f, 3f, 1f, 2f)
    Canvas(modifier = modifier) {
        val totalUnits = widths.sum()
        val unitW = size.width / totalUnits
        var x = 0f
        widths.forEachIndexed { idx, w ->
            val barW = w * unitW
            if (idx % 2 == 0) {
                val barColor = if (idx % 6 == 0) Color(0xFFA5B4FC) else Color(0xFFE0E7FF)
                drawRect(
                    color = barColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height)
                )
            }
            x += barW
        }
    }
}

@Composable
fun StatusChip(text: String, textColor: Color, bgColor: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
    }
}
