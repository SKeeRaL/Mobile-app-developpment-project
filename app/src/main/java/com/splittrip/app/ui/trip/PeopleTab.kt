package com.splittrip.app.ui.trip

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Dialog
import com.splittrip.app.R
import com.splittrip.app.ui.components.ConfirmDialog
import com.splittrip.app.ui.components.DialogPanel
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.theme.TABULAR
import com.splittrip.app.ui.trips.TripEdit
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.TripDetailDto
import java.time.LocalDate

/**
 * SPEC 9 item 5 People: the invite code (copy, share, replace for the owner), the people with whether they joined,
 * rename on tap, remove for the owner (confirmed), an add field, and for the owner *Edit trip* / *Delete trip*.
 */
@Composable
fun PeopleTab(data: TripView, state: TripUiState, actions: TripActions) {
    var newPerson by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var removingId by rememberSaveable { mutableStateOf<String?>(null) }
    var rotating by rememberSaveable { mutableStateOf(false) }
    var deletingTrip by rememberSaveable { mutableStateOf(false) }
    // A successful add/rename clears the field and closes the dialog (counted, so a rotation does not clear twice).
    var seenSaved by rememberSaveable { mutableIntStateOf(state.personSaved) }
    LaunchedEffect(state.personSaved) {
        if (state.personSaved != seenSaved) {
            seenSaved = state.personSaved
            newPerson = ""
            editingId = null
        }
    }
    val participants = data.trip.participants

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "invite") { InviteCode(data, actions, onRotate = { rotating = true }) }
        item(key = "people-label") {
            Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xxl)) {
                SectionLabel(stringResource(R.string.people_label), color = SplitTripTheme.colors.ink)
                Spacer(Modifier.height(Space.s))
                EmphasisRule()
            }
        }
        items(participants, key = { it.id }) { person ->
            PersonRow(person, data, onClick = {
                actions.onClearPersonError()
                editingId = person.id
            })
        }
        item(key = "add") {
            AddPerson(
                value = newPerson,
                onValueChange = {
                    newPerson = it
                    if (editingId == null) actions.onClearPersonError()
                },
                error = state.personError.takeIf { editingId == null }?.let { stringResource(it) },
                enabled = !state.locked,
                onAdd = { actions.onAddPerson(newPerson) },
            )
        }
        if (data.isOwner) {
            item(key = "manage") {
                ManageTrip(
                    enabled = !state.locked,
                    onEdit = { actions.onEditTrip(data.trip.toEdit()) },
                    onDelete = { deletingTrip = true },
                )
            }
        }
    }

    editingId?.let { id -> participants.firstOrNull { it.id == id } }?.let { person ->
        RenameDialog(
            person = person,
            canRemove = data.isOwner && person.userId != data.trip.ownerUserId,
            error = state.personError?.let { stringResource(it) },
            busy = state.locked,
            onSave = { name -> actions.onRenamePerson(person.id, name) },
            onRemove = {
                editingId = null
                removingId = person.id
            },
            onDismiss = {
                editingId = null
                actions.onClearPersonError()
            },
        )
    }
    removingId?.let { id -> participants.firstOrNull { it.id == id } }?.let { person ->
        ConfirmDialog(
            title = stringResource(R.string.people_remove_title, person.name),
            message = stringResource(if (person.userId != null) R.string.people_remove_body_linked else R.string.people_remove_body),
            confirmLabel = stringResource(R.string.people_remove_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                removingId = null
                actions.onRemovePerson(person.id)
            },
            onDismiss = { removingId = null },
        )
    }
    if (rotating) {
        ConfirmDialog(
            title = stringResource(R.string.people_rotate_title),
            message = stringResource(R.string.people_rotate_body),
            confirmLabel = stringResource(R.string.people_rotate_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                rotating = false
                actions.onRotateCode()
            },
            onDismiss = { rotating = false },
        )
    }
    if (deletingTrip) {
        ConfirmDialog(
            title = stringResource(R.string.trip_delete_title, data.trip.name),
            message = stringResource(R.string.trip_delete_body),
            confirmLabel = stringResource(R.string.trip_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                deletingTrip = false
                actions.onDeleteTrip()
            },
            onDismiss = { deletingTrip = false },
        )
    }
}

/** Owner only, at the end of the People tab: edit the trip's name, currency and dates, or delete it (confirmed). */
@Composable
private fun ManageTrip(enabled: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(start = Space.gutter, end = Space.gutter, bottom = Space.xl)) {
        SectionLabel(stringResource(R.string.trip_manage_label), color = SplitTripTheme.colors.ink)
        Spacer(Modifier.height(Space.s))
        EmphasisRule()
        Spacer(Modifier.height(Space.xs))
        TextAction(stringResource(R.string.trip_edit), onEdit, enabled = enabled, alignToGutter = true)
        TextAction(stringResource(R.string.trip_delete), onDelete, enabled = enabled, destructive = true, alignToGutter = true)
    }
}

private fun TripDetailDto.toEdit() = TripEdit(
    tripId = id,
    name = name,
    baseCurrency = baseCurrency,
    startDate = startDate?.let(LocalDate::parse),
    endDate = endDate?.let(LocalDate::parse),
)

@Composable
private fun InviteCode(data: TripView, actions: TripActions, onRotate: () -> Unit) {
    val colors = SplitTripTheme.colors
    val code = data.trip.inviteCode
    val shareText = stringResource(R.string.people_invite_share_text, data.trip.name, code)
    val chooser = stringResource(R.string.people_invite_share)
    // Spelled out character by character, so TalkBack does not read "K7QM2XPA" as a word.
    val spoken = stringResource(R.string.people_invite_spoken, code.toCharArray().joinToString(" "))
    Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xl)) {
        SectionLabel(stringResource(R.string.people_invite_label))
        Spacer(Modifier.height(Space.s))
        Text(
            code,
            style = SplitTripTheme.type.headline.copy(fontFeatureSettings = TABULAR, letterSpacing = 0.12.em),
            color = colors.ink,
            modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        )
        Spacer(Modifier.height(Space.xs))
        Text(stringResource(R.string.people_invite_body), style = SplitTripTheme.type.body, color = colors.muted)
        // The whole row moves by the buttons' inner padding, so the first label starts on the gutter and gaps stay even.
        FlowRow(Modifier.padding(top = Space.xs).offset(x = -Space.s)) {
            TextAction(stringResource(R.string.people_invite_copy), { actions.onCopyCode(code) })
            TextAction(stringResource(R.string.people_invite_share), { actions.onShare(shareText, chooser) })
            if (data.isOwner) TextAction(stringResource(R.string.people_invite_new), onRotate)
        }
    }
}

@Composable
private fun PersonRow(person: ParticipantDto, data: TripView, onClick: () -> Unit) {
    val joined = stringResource(if (person.userId != null) R.string.people_linked else R.string.people_not_linked)
    val isOwner = person.userId != null && person.userId == data.trip.ownerUserId
    val owner = stringResource(R.string.people_owner)
    ListRow(
        title = if (person.id == data.myParticipantId) stringResource(R.string.person_you, person.name) else person.name,
        subtitle = if (isOwner) stringResource(R.string.people_subtitle_owner, joined, owner) else joined,
        subtitleStacked = if (isOwner) "$joined\n$owner" else null,
        onClick = onClick,
    )
}

@Composable
private fun AddPerson(value: String, onValueChange: (String) -> Unit, error: String?, enabled: Boolean, onAdd: () -> Unit) {
    Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xl, bottom = Space.xl)) {
        Row(verticalAlignment = Alignment.Bottom) {
            LabeledTextField(
                value = value,
                onValueChange = onValueChange,
                label = stringResource(R.string.field_add_person),
                placeholder = stringResource(R.string.field_add_person_hint),
                error = error,
                showErrorText = false,
                imeAction = ImeAction.Done,
                onImeAction = onAdd,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Space.s))
            TextAction(stringResource(R.string.action_add_person), onAdd, Modifier.heightIn(min = Size.field), enabled = enabled)
        }
        if (error != null) {
            Spacer(Modifier.height(Space.xs))
            Text(error, style = SplitTripTheme.type.body, color = SplitTripTheme.colors.error)
        }
    }
}

@Composable
private fun RenameDialog(
    person: ParticipantDto,
    canRemove: Boolean,
    error: String?,
    busy: Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(person.id) { mutableStateOf(person.name) }
    Dialog(onDismissRequest = onDismiss) {
        DialogPanel(
            title = stringResource(R.string.people_rename_title, person.name),
            message = null,
            content = {
                Spacer(Modifier.height(Space.l))
                LabeledTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.people_rename_field),
                    error = error,
                    imeAction = ImeAction.Done,
                    onImeAction = { onSave(name) },
                )
                if (canRemove) {
                    Spacer(Modifier.height(Space.s))
                    TextAction(stringResource(R.string.people_remove), onRemove, destructive = true, alignToGutter = true)
                }
            },
        ) {
            TextAction(stringResource(R.string.action_cancel), onDismiss)
            TextAction(stringResource(R.string.action_save), { onSave(name) }, enabled = !busy)
        }
    }
}
