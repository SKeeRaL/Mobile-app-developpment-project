package com.splittrip.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splittrip.app.model.Currency
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.components.AppBar
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.ChoiceChips
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel

@Composable
fun ProfileScreen(vm: AppViewModel) {
    val user = vm.user ?: return
    var name by remember(user.id) { mutableStateOf(user.name) }
    var currency by remember(user.id) { mutableStateOf(user.homeCurrency) }
    val changed = name.trim() != user.name || currency != user.homeCurrency

    Scaffold(topBar = { AppBar("Profile", onBack = { vm.back() }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(user.name, Modifier.size(56.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(user.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(user.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(28.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            SectionLabel("Home currency")
            Text(
                "New trips settle up in this currency by default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            ChoiceChips(Currency.entries.toList(), currency, { "${it.symbol} ${it.name}" }) { currency = it }

            ErrorText(vm.error)
            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { vm.updateProfile(name, currency) },
                enabled = changed && name.isNotBlank() && !vm.busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Save", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { vm.signOut() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Sign out", color = MaterialTheme.colorScheme.error) }
        }
    }
}
