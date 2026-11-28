package com.wifilogger.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifilogger.app.domain.model.SsidRule
import com.wifilogger.app.ui.components.EmptyState

/** Elenco e modifica delle regole SSID -> operatore. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SsidRulesScreen(
    onBack: () -> Unit,
    viewModel: SsidRulesViewModel = viewModel(factory = SsidRulesViewModel.Factory),
) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val testSsid by viewModel.testSsid.collectAsStateWithLifecycle()
    val testResult by viewModel.testResult.collectAsStateWithLifecycle()

    // null = nessun dialog; id 0 = nuova regola
    var editing by remember { mutableStateOf<SsidRule?>(null) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Regole SSID") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
                    }
                },
                actions = {
                    IconButton(onClick = { showResetDialog = true }) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = "Ripristina predefinite")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = SsidRule(pattern = "", operatorName = "", priority = viewModel.nextPriority())
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Nuova regola") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Le regole sono espressioni regolari (senza distinzione tra maiuscole e minuscole) " +
                                "provate in ordine di priorità: vince la prima che trova corrispondenza nell'SSID. " +
                                "Esempio: ^TIM[-_ ] riconosce \"TIM-12345678\".",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = testSsid,
                            onValueChange = viewModel::setTestSsid,
                            label = { Text("Prova un SSID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        testResult?.let {
                            Spacer(Modifier.height(8.dp))
                            Text("Risultato: $it", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (rules.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Tune,
                        title = "Nessuna regola",
                        message = "Aggiungi una regola o ripristina quelle predefinite.",
                        actionLabel = "Ripristina predefinite",
                        onAction = viewModel::resetToDefaults,
                        modifier = Modifier.height(360.dp),
                    )
                }
            }
            items(rules, key = { it.id }) { rule ->
                ListItem(
                    modifier = Modifier.clickable { editing = rule },
                    overlineContent = { Text("Priorità ${rule.priority}") },
                    headlineContent = { Text(rule.operatorName) },
                    supportingContent = { Text(rule.pattern, fontFamily = FontFamily.Monospace) },
                    trailingContent = {
                        Switch(checked = rule.enabled, onCheckedChange = { viewModel.toggle(rule, it) })
                    },
                )
                HorizontalDivider()
            }
        }
    }

    editing?.let { rule ->
        RuleEditDialog(
            initial = rule,
            onDismiss = { editing = null },
            onSave = {
                viewModel.save(it)
                editing = null
            },
            onDelete = if (rule.id != 0L) {
                {
                    viewModel.delete(rule)
                    editing = null
                }
            } else {
                null
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Ripristinare le regole predefinite?") },
            text = { Text("Le regole personalizzate verranno sostituite da quelle predefinite per gli operatori italiani.") },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    viewModel.resetToDefaults()
                }) { Text("Ripristina") }
            },
            dismissButton = { TextButton(onClick = { showResetDialog = false }) { Text("Annulla") } },
        )
    }
}

@Composable
private fun RuleEditDialog(
    initial: SsidRule,
    onDismiss: () -> Unit,
    onSave: (SsidRule) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var pattern by rememberSaveable { mutableStateOf(initial.pattern) }
    var operatorName by rememberSaveable { mutableStateOf(initial.operatorName) }
    var priorityText by rememberSaveable { mutableStateOf(initial.priority.toString()) }

    val patternError = if (pattern.isEmpty()) null else SsidRulesViewModel.validatePattern(pattern)
    val priority = priorityText.toIntOrNull()
    val canSave = pattern.isNotBlank() && patternError == null && operatorName.isNotBlank() && priority != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Nuova regola" else "Modifica regola") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = { Text("Pattern (regex)") },
                    isError = patternError != null,
                    supportingText = { Text(patternError ?: "Es. ^Vodafone[-_ ]") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = operatorName,
                    onValueChange = { operatorName = it },
                    label = { Text("Operatore") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = priorityText,
                    onValueChange = { v -> priorityText = v.filter { it.isDigit() }.take(5) },
                    label = { Text("Priorità (più bassa = provata prima)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        initial.copy(
                            pattern = pattern.trim(),
                            operatorName = operatorName.trim(),
                            priority = priority ?: initial.priority,
                        )
                    )
                },
            ) { Text("Salva") }
        },
        dismissButton = {
            Column {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Annulla") }
            }
        },
    )
}
