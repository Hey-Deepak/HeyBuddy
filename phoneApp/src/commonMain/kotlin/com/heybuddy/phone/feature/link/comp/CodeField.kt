package com.heybuddy.phone.feature.link.comp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.sp
import com.heybuddy.base.ui.theme.HeyColors

private val CODE_STYLE = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 22.sp,
    letterSpacing = 2.sp
)

/** Outlined "Code from your Mac": capitals and dashes appear by themselves. */
@Composable
fun CodeField(
    modifier: Modifier = Modifier,
    value: TextFieldValue,
    error: String?,
    focusRequester: FocusRequester,
    onValueChange: (TextFieldValue) -> Unit,
    onDone: () -> Unit
) {
    OutlinedTextField(
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = "Code from your Mac") },
        placeholder = {
            Text(
                text = "XXXX-XXXX-XXXX",
                style = CODE_STYLE,
                color = HeyColors.TextDim
            )
        },
        supportingText = {
            Text(text = error ?: "12 characters. Pasting the whole link works too.")
        },
        isError = error != null,
        singleLine = true,
        textStyle = CODE_STYLE,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Go
        ),
        keyboardActions = KeyboardActions(onGo = { onDone() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = HeyColors.Amber,
            focusedLabelColor = HeyColors.Amber,
            unfocusedBorderColor = HeyColors.Border,
            cursorColor = HeyColors.Amber,
            focusedContainerColor = HeyColors.Input,
            unfocusedContainerColor = HeyColors.Input,
            focusedSupportingTextColor = HeyColors.TextMid,
            unfocusedSupportingTextColor = HeyColors.TextMid
        )
    )
}
