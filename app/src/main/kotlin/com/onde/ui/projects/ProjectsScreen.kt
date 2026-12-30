package com.onde.ui.projects

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onde.R
import com.onde.data.Project
import com.onde.data.ProjectSummary
import com.onde.plan.DistanceUnit
import com.onde.plan.PlanDocument
import com.onde.plan.parseDistance
import com.onde.ui.common.ActionIcon
import com.onde.ui.common.FormDialog
import com.onde.ui.common.SecondaryText
import com.onde.ui.common.TextInput
import com.onde.ui.common.UnitChips

private val PlanTypes = arrayOf("image/*", "application/pdf")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    viewModel: ProjectsViewModel,
    onOpen: (Long) -> Unit,
    onCreated: (CreatedProject) -> Unit,
    onOpenTelemetry: () -> Unit,
) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isSketchDialogOpen by rememberSaveable { mutableStateOf(false) }
    var renamed by remember { mutableStateOf<Project?>(null) }
    var deleted by remember { mutableStateOf<Project?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::openDocument)
    }

    val message = state.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbars.showSnackbar(message)
            viewModel.onMessageShown()
        }
    }
    LaunchedEffect(state.created) {
        state.created?.let {
            viewModel.onCreatedOpened()
            onCreated(it)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = { ActionIcon(R.drawable.ic_wifi, R.string.projects_live, onOpenTelemetry) },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding()) {
                if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { picker.launch(PlanTypes) },
                        modifier = Modifier.weight(1f),
                        enabled = !state.isBusy,
                    ) { Text(stringResource(R.string.projects_import)) }
                    OutlinedButton(
                        onClick = { isSketchDialogOpen = true },
                        modifier = Modifier.weight(1f),
                        enabled = !state.isBusy,
                    ) { Text(stringResource(R.string.projects_sketch)) }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { insets ->
        val summaries = projects ?: return@Scaffold
        if (summaries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(insets).padding(32.dp), contentAlignment = Alignment.Center) {
                SecondaryText(stringResource(R.string.projects_empty))
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(summaries, key = { it.project.id }) { summary ->
                ProjectCard(
                    summary = summary,
                    onOpen = { onOpen(summary.project.id) },
                    onRename = { renamed = summary.project },
                    onDelete = { deleted = summary.project },
                )
            }
        }
    }

    state.document?.let {
        ImportDialog(it, onImport = viewModel::importDocument, onDismiss = viewModel::discardDocument)
    }
    if (isSketchDialogOpen) {
        SketchDialog(
            onCreate = { name, width, length ->
                isSketchDialogOpen = false
                viewModel.createSketch(name, width, length)
            },
            onDismiss = { isSketchDialogOpen = false },
        )
    }
    renamed?.let { project ->
        RenameDialog(
            project = project,
            onRename = {
                viewModel.rename(project, it)
                renamed = null
            },
            onDismiss = { renamed = null },
        )
    }
    deleted?.let { project ->
        FormDialog(
            title = stringResource(R.string.project_delete_title, project.name),
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                viewModel.delete(project)
                deleted = null
            },
            onDismiss = { deleted = null },
        ) { Text(stringResource(R.string.project_delete_message)) }
    }
}

@Composable
private fun ProjectCard(
    summary: ProjectSummary,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var isMenuOpen by remember { mutableStateOf(false) }
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(summary.project.name, style = MaterialTheme.typography.titleMedium)
                val date = DateUtils.formatDateTime(context, summary.project.createdAt, DateUtils.FORMAT_SHOW_DATE)
                val pins = pluralStringResource(R.plurals.projects_pins, summary.pinCount, summary.pinCount)
                SecondaryText("$date · $pins")
            }
            Box {
                ActionIcon(R.drawable.ic_more, R.string.action_more, { isMenuOpen = true })
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename)) },
                        onClick = {
                            isMenuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        onClick = {
                            isMenuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportDialog(document: PlanDocument, onImport: (String, Int) -> Unit, onDismiss: () -> Unit) {
    val defaultName = stringResource(R.string.project_default_name)
    var name by rememberSaveable { mutableStateOf(document.name.ifBlank { defaultName }) }
    var page by rememberSaveable { mutableStateOf("1") }
    val pageIndex = page.trim().toIntOrNull()?.minus(1)?.takeIf { it in 0 until document.pageCount }
    FormDialog(
        title = stringResource(R.string.project_import_title),
        confirm = stringResource(R.string.action_create),
        onConfirm = if (name.isBlank() || pageIndex == null) null else ({ onImport(name.trim(), pageIndex) }),
        onDismiss = onDismiss,
    ) {
        TextInput(name, { name = it }, stringResource(R.string.project_name))
        if (document.pageCount > 1) {
            TextInput(
                value = page,
                onValueChange = { page = it },
                label = stringResource(R.string.project_page, document.pageCount),
                keyboardType = KeyboardType.Number,
            )
        }
    }
}

@Composable
private fun SketchDialog(onCreate: (String, Float, Float) -> Unit, onDismiss: () -> Unit) {
    val defaultName = stringResource(R.string.project_default_name)
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var width by rememberSaveable { mutableStateOf("") }
    var length by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(DistanceUnit.METERS) }
    val widthMeters = parseDistance(width, unit)
    val lengthMeters = parseDistance(length, unit)
    FormDialog(
        title = stringResource(R.string.project_sketch_title),
        confirm = stringResource(R.string.action_create),
        onConfirm = if (name.isBlank() || widthMeters == null || lengthMeters == null) {
            null
        } else {
            { onCreate(name.trim(), widthMeters, lengthMeters) }
        },
        onDismiss = onDismiss,
    ) {
        TextInput(name, { name = it }, stringResource(R.string.project_name))
        SecondaryText(stringResource(R.string.project_sketch_hint))
        TextInput(width, { width = it }, stringResource(R.string.project_width), KeyboardType.Decimal)
        TextInput(length, { length = it }, stringResource(R.string.project_length), KeyboardType.Decimal)
        UnitChips(unit, { unit = it })
    }
}

@Composable
private fun RenameDialog(project: Project, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(project.name) }
    FormDialog(
        title = stringResource(R.string.action_rename),
        confirm = stringResource(R.string.action_save),
        onConfirm = if (name.isBlank()) null else ({ onRename(name.trim()) }),
        onDismiss = onDismiss,
    ) { TextInput(name, { name = it }, stringResource(R.string.project_name)) }
}
