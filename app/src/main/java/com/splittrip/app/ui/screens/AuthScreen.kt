package com.splittrip.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splittrip.app.model.Currency
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.components.ChoiceChips
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.theme.SplitBlue

/** Sign-in and sign-up share one layout; [signUp] adds the name and home-currency fields. */
@Composable
fun AuthScreen(vm: AppViewModel, signUp: Boolean) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(Currency.KRW) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    fun submit() {
        localError = when {
            signUp && name.isBlank() -> "Enter your name"
            !email.contains("@") || !email.contains(".") -> "Enter a valid email"
            password.length < 8 -> "Password needs at least 8 characters"
            else -> null
        }
        if (localError != null) return
        if (signUp) vm.signUp(name, email, password, currency) else vm.signIn(email, password)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text(
            buildAnnotatedString {
                append("Split")
                withStyle(SpanStyle(color = SplitBlue)) { append("Trip") }
            },
            fontSize = 48.sp,
            fontWeight = FontWeight.Black,
        )
        Text(
            "Split trip expenses in any currency and settle up with as few payments as possible.",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(40.dp))

        Text(
            if (signUp) "Create your account" else "Welcome back",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(16.dp))

        if (signUp) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            supportingText = if (signUp) ({ Text("At least 8 characters") }) else null,
            modifier = Modifier.fillMaxWidth(),
        )

        if (signUp) {
            Spacer(Modifier.height(16.dp))
            SectionLabel("Home currency")
            Spacer(Modifier.height(8.dp))
            ChoiceChips(Currency.entries.toList(), currency, { "${it.symbol} ${it.name}" }) { currency = it }
        }

        Spacer(Modifier.height(8.dp))
        ErrorText(localError ?: vm.error)
        Spacer(Modifier.height(8.dp))

        Button(
            onClick = ::submit,
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(if (signUp) "Sign up" else "Sign in", fontWeight = FontWeight.Bold)
        }

        TextButton(
            onClick = {
                localError = null
                if (signUp) vm.back() else vm.go(Screen.SignUp)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (signUp) "I already have an account" else "New here? Create an account")
        }
    }
}
