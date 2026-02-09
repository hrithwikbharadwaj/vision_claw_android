/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.meta.wearable.dat.visionclaw.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.visionclaw.ui.AppPrimary
import com.meta.wearable.dat.visionclaw.ui.DestructiveBackground
import com.meta.wearable.dat.visionclaw.ui.DestructiveForeground

enum class ButtonStyle {
    PRIMARY, SECONDARY, DESTRUCTIVE;

    val backgroundColor: Color
        get() = when (this) {
            PRIMARY -> AppPrimary
            SECONDARY -> Color(0xFF404040)
            DESTRUCTIVE -> DestructiveBackground
        }

    val foregroundColor: Color
        get() = when (this) {
            PRIMARY, SECONDARY -> Color.White
            DESTRUCTIVE -> DestructiveForeground
        }
}

@Composable
fun CustomButton(
    title: String,
    style: ButtonStyle,
    isDisabled: Boolean = false,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = !isDisabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(30.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = style.backgroundColor,
            contentColor = style.foregroundColor,
            disabledContainerColor = style.backgroundColor.copy(alpha = 0.6f),
            disabledContentColor = style.foregroundColor.copy(alpha = 0.6f)
        )
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
