package com.tkno.gallery.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Standard Squircle shape (RoundedCornerShape 20.dp) for all buttons across the application.
 */
val AppButtonShape: Shape = RoundedCornerShape(20.dp)

/**
 * Flat M3 button elevation (0.dp) with no drop shadow, matching the modern flat design.
 */
@Composable
fun flatButtonElevation(
    defaultElevation: Dp = 0.dp,
    pressedElevation: Dp = 0.dp,
    focusedElevation: Dp = 0.dp,
    hoveredElevation: Dp = 0.dp,
    disabledElevation: Dp = 0.dp,
): ButtonElevation = ButtonDefaults.buttonElevation(
    defaultElevation = defaultElevation,
    pressedElevation = pressedElevation,
    focusedElevation = focusedElevation,
    hoveredElevation = hoveredElevation,
    disabledElevation = disabledElevation,
)

@Composable
fun OutlinedButtonWithIcon(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icon: ImageVector,
    text: String,
    shape: Shape = AppButtonShape,
    elevation: ButtonElevation = flatButtonElevation(),
    contentColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = Color.Unspecified,
) {
    OutlinedButton(
        modifier = modifier,
        onClick = onClick,
        shape = shape,
        elevation = elevation,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
    ) {
        Icon(
            modifier = Modifier.size(ButtonDefaults.IconSize),
            imageVector = icon,
            contentDescription = null,
        )
        Text(modifier = Modifier.padding(start = 8.dp), text = text, color = textColor)
    }
}

@Composable
fun FilledButtonWithIcon(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    text: String,
    enabled: Boolean = true,
    shape: Shape = AppButtonShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation = flatButtonElevation(),
    onClick: () -> Unit,
) {
    Button(
        modifier = modifier,
        onClick = onClick,
        shape = shape,
        colors = colors,
        elevation = elevation,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        enabled = enabled,
    ) {
        Icon(modifier = Modifier.size(18.dp), imageVector = icon, contentDescription = null)
        Text(modifier = Modifier.padding(start = 6.dp), text = text)
    }
}

@Composable
fun BackButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconButton(
        modifier = modifier,
        onClick = onClick,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
fun BackButton(
    onClick: () -> Unit,
) {
    BackButton(modifier = Modifier, onClick = onClick)
}

@Composable
fun DismissButton(
    modifier: Modifier = Modifier,
    text: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        modifier = modifier,
        onClick = onClick,
        shape = AppButtonShape,
        elevation = flatButtonElevation(),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(modifier = Modifier.size(18.dp), imageVector = Icons.Outlined.Cancel, contentDescription = null)
        Text(modifier = Modifier.padding(start = 6.dp), text = text)
    }
}
