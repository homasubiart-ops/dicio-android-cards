package org.stypox.dicio.cards

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import org.stypox.dicio.R
import javax.inject.Inject

@HiltViewModel
class CardsSettingsViewModel @Inject constructor(
    val repository: CardsRepository,
) : ViewModel()

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun CardsSettingsScreen(
    navigationIcon: @Composable () -> Unit,
    viewModel: CardsSettingsViewModel = hiltViewModel(),
) {
    val cards by viewModel.repository.cards.collectAsState()
    val triggers by viewModel.repository.triggers.collectAsState()
    val repo = viewModel.repository
    var editingCard by remember { mutableStateOf<Card?>(null) }
    var showCardDialog by remember { mutableStateOf(false) }
    var editingTrigger by remember { mutableStateOf<PersonalTrigger?>(null) }
    var showTriggerDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cards_settings_title)) },
                navigationIcon = navigationIcon,
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            item {
                Text(
                    stringResource(R.string.cards_settings_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            item {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        "Fiches",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        editingCard = null
                        showCardDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Ajouter")
                    }
                }
            }
            items(cards, key = { it.id }) { card ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            editingCard = card
                            showCardDialog = true
                        },
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(card.name, style = MaterialTheme.typography.titleSmall)
                        Text("Mots-clés : ${card.keywords.joinToString(", ")}")
                        Text("Téléphone : ${card.phone} | Adresse : ${card.address} | Site : ${card.site}")
                        Text("Utilisations : ${card.usage}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
            item {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        "Déclencheurs personnels",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        editingTrigger = null
                        showTriggerDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Ajouter")
                    }
                }
            }
            items(triggers, key = { it.id }) { trigger ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            editingTrigger = trigger
                            showTriggerDialog = true
                        },
                ) {
                    Row(Modifier.padding(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(trigger.keywords.joinToString(", "), style = MaterialTheme.typography.titleSmall)
                            Text(
                                when (val target = trigger.target) {
                                    is TriggerTarget.Skill -> "Action : ${target.action}"
                                    is TriggerTarget.App -> "Application : ${target.packageName}"
                                    is TriggerTarget.Url -> "Lien : ${target.url}"
                                }
                            )
                            val warning = repo.collisionWarning(trigger.keywords)
                            if (warning != null) {
                                Text(
                                    "Chevauche Dicio : $warning (le déclencheur personnel est prioritaire)",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        IconButton(onClick = { repo.deleteTrigger(trigger.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showCardDialog) {
        CardEditorDialog(
            initial = editingCard,
            onDismiss = { showCardDialog = false },
            onSave = { card -> repo.saveCard(card); showCardDialog = false },
            onDelete = editingCard?.let { { repo.deleteCard(it.id); showCardDialog = false } },
        )
    }
    if (showTriggerDialog) {
        TriggerEditorDialog(
            initial = editingTrigger,
            collisionWarning = { repo.collisionWarning(it) },
            onDismiss = { showTriggerDialog = false },
            onSave = { trigger -> repo.saveTrigger(trigger); showTriggerDialog = false },
            onDelete = editingTrigger?.let { { repo.deleteTrigger(it.id); showTriggerDialog = false } },
        )
    }
}

@Composable
private fun CardEditorDialog(
    initial: Card?,
    onDismiss: () -> Unit,
    onSave: (Card) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var keywords by remember { mutableStateOf(initial?.keywords?.joinToString(", ") ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var site by remember { mutableStateOf(initial?.site ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouvelle fiche" else "Modifier la fiche") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom") })
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    label = { Text("Mots-clés (séparés par des virgules)") },
                )
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Téléphone") })
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Adresse") })
                OutlinedTextField(value = site, onValueChange = { site = it }, label = { Text("Site / URL") })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val keywordList = keywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (name.isBlank() || keywordList.isEmpty()) return@TextButton
                onSave(
                    Card(
                        id = initial?.id ?: "card_${System.currentTimeMillis()}",
                        keywords = keywordList,
                        name = name.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        site = site.trim(),
                        usage = initial?.usage ?: 0,
                    )
                )
            }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Supprimer") }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cards_cancel)) }
            }
        },
    )
}

@Composable
private fun TriggerEditorDialog(
    initial: PersonalTrigger?,
    collisionWarning: (List<String>) -> String?,
    onDismiss: () -> Unit,
    onSave: (PersonalTrigger) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var keywords by remember { mutableStateOf(initial?.keywords?.joinToString(", ") ?: "") }
    var targetKind by remember {
        mutableStateOf(
            when (initial?.target) {
                is TriggerTarget.App -> "app"
                is TriggerTarget.Url -> "url"
                else -> "skill"
            }
        )
    }
    var skillAction by remember {
        mutableStateOf(
            (initial?.target as? TriggerTarget.Skill)?.action ?: PersonalAction.FLASHLIGHT
        )
    }
    var packageName by remember {
        mutableStateOf((initial?.target as? TriggerTarget.App)?.packageName ?: "")
    }
    var url by remember { mutableStateOf((initial?.target as? TriggerTarget.Url)?.url ?: "") }
    val context = LocalContext.current
    val pickApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.component?.packageName?.let { packageName = it }
        }
    }

    val keywordList = keywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val warning = collisionWarning(keywordList)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouveau déclencheur" else "Modifier le déclencheur") },
        text = {
            Column {
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    label = { Text("Mots / phrases (séparés par des virgules)") },
                )
                if (warning != null) {
                    Text(
                        "Chevauche Dicio : $warning (le déclencheur personnel est prioritaire)",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    FilterChip(
                        selected = targetKind == "skill",
                        onClick = { targetKind = "skill" },
                        label = { Text("Action") },
                    )
                    FilterChip(
                        selected = targetKind == "app",
                        onClick = { targetKind = "app" },
                        label = { Text("Application") },
                    )
                    FilterChip(
                        selected = targetKind == "url",
                        onClick = { targetKind = "url" },
                        label = { Text("Lien") },
                    )
                }
                if (targetKind == "skill") {
                    Row {
                        FilterChip(
                            selected = skillAction == PersonalAction.FLASHLIGHT,
                            onClick = { skillAction = PersonalAction.FLASHLIGHT },
                            label = { Text("Lampe") },
                        )
                        FilterChip(
                            selected = skillAction == PersonalAction.QR_SCANNER,
                            onClick = { skillAction = PersonalAction.QR_SCANNER },
                            label = { Text("Scanner QR") },
                        )
                    }
                } else if (targetKind == "app") {
                    OutlinedTextField(
                        value = packageName,
                        onValueChange = { packageName = it },
                        label = { Text("Nom de paquet (ex. org.jellyfin.mobile)") },
                    )
                    OutlinedButton(onClick = {
                        pickApp.launch(
                            Intent.createChooser(
                                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                                "Choisir une application",
                            )
                        )
                    }) { Text("Choisir une appli") }
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (keywordList.isEmpty()) return@TextButton
                val target = when (targetKind) {
                    "app" -> TriggerTarget.App(packageName.trim())
                    "url" -> TriggerTarget.Url(url.trim())
                    else -> TriggerTarget.Skill(skillAction)
                }
                onSave(
                    PersonalTrigger(
                        id = initial?.id ?: "trigger_${System.currentTimeMillis()}",
                        keywords = keywordList,
                        target = target,
                        usage = initial?.usage ?: 0,
                    )
                )
            }) { Text("Enregistrer") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Supprimer") }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cards_cancel)) }
            }
        },
    )
}
