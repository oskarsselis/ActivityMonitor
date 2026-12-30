package com.example.activitycounter.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.activitycounter.model.ChecklistItem
import com.example.activitycounter.model.NoteDraft
import com.example.activitycounter.model.idsMovingWith
import com.example.activitycounter.model.moved
import com.example.activitycounter.model.rowsSwappedByMove
import com.example.activitycounter.model.withChecked
import com.example.activitycounter.model.withChild
import com.example.activitycounter.model.withItemAfter
import com.example.activitycounter.model.without
import com.example.activitycounter.ui.components.checkedTextColor
import com.example.activitycounter.ui.components.greyCheckboxColors
import com.example.activitycounter.ui.theme.DragHandleIcon
import com.example.activitycounter.ui.theme.NOTE_COLORS
import com.example.activitycounter.ui.theme.PushPinIcon
import com.example.activitycounter.ui.theme.noteColor
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    draft: NoteDraft,
    onChange: ((NoteDraft) -> NoteDraft) -> Unit,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onAppBackgrounded: () -> Unit
) {
    BackHandler(onBack = onClose)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onAppBackgrounded() }

    var showDeleteDialog by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val textFocus = remember { FocusRequester() }
    // Checklist item that should take focus once it's on screen
    var focusItemId by remember { mutableStateOf<Long?>(null) }

    // Start typing straight away in a new note
    LaunchedEffect(Unit) {
        if (draft.isBlank) titleFocus.requestFocus()
    }

    val background by animateColorAsState(
        noteColor(draft.colorIndex, default = MaterialTheme.colorScheme.surface),
        label = "noteBackground"
    )

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = background,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconToggleButton(
                        checked = draft.isPinned,
                        onCheckedChange = { pinned -> onChange { it.copy(isPinned = pinned) } }
                    ) {
                        Icon(
                            imageVector = PushPinIcon,
                            contentDescription = if (draft.isPinned) "Unpin" else "Pin",
                            tint = if (draft.isPinned) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete note")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = background,
                    scrolledContainerColor = background
                )
            )
        },
        bottomBar = {
            ColorPicker(
                selected = draft.colorIndex,
                onSelect = { index -> onChange { it.copy(colorIndex = index) } }
            )
        }
    ) { padding ->
        val scrollState = rememberScrollState()
        // The visible part of the note on screen, for scrolling while an item is dragged near its edge
        var viewport by remember { mutableStateOf(Rect.Zero) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .onGloballyPositioned { viewport = it.boundsInRoot() }
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            PlainTextField(
                value = draft.title,
                onValueChange = { title -> onChange { it.copy(title = title.replace('\n', ' ')) } },
                placeholder = "Title",
                textStyle = MaterialTheme.typography.headlineSmall,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = {
                    if (!draft.isChecklist) {
                        textFocus.requestFocus()
                    } else if (draft.items.isNotEmpty()) {
                        focusItemId = draft.items.first().id
                    }
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocus)
            )

            NoteTypeSelector(
                isChecklist = draft.isChecklist,
                onSelect = { checklist -> onChange { it.withChecklist(checklist) } }
            )

            if (draft.isChecklist) {
                ChecklistEditor(
                    items = draft.items,
                    onUpdate = { transform -> onChange { it.copy(items = transform(it.items)) } },
                    focusItemId = focusItemId,
                    onFocusItem = { focusItemId = it },
                    scrollState = scrollState,
                    viewport = viewport,
                    noteBackground = background
                )
            } else {
                PlainTextField(
                    value = draft.text,
                    onValueChange = { text -> onChange { it.copy(text = text) } },
                    placeholder = "Note",
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp)
                        .focusRequester(textFocus)
                )
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete this note?") },
            text = { Text("This can’t be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteTypeSelector(isChecklist: Boolean, onSelect: (Boolean) -> Unit) {
    val options = listOf(false to "Text", true to "Checklist")
    SingleChoiceSegmentedButtonRow(modifier = Modifier.padding(vertical = 12.dp)) {
        options.forEachIndexed { index, (checklist, label) ->
            SegmentedButton(
                selected = isChecklist == checklist,
                onClick = { onSelect(checklist) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = Color.Transparent)
            ) {
                Text(label)
            }
        }
    }
}

// The checklist rows being dragged by a handle, and how far they are from their place in the list
private class ChecklistDrag {
    var itemId by mutableStateOf<Long?>(null)
    var offset by mutableFloatStateOf(0f)

    // Where the finger is on screen (NaN if unknown), for scrolling near the edges
    var pointerY = Float.NaN

    // The list as it is right now, including moves that the screen hasn't redrawn yet
    var items: List<ChecklistItem> = emptyList()
    val rowHeights = mutableMapOf<Long, Int>()
}

@Composable
private fun ChecklistEditor(
    items: List<ChecklistItem>,
    // Changes are applied to the latest list, so quick successive edits aren't lost
    onUpdate: ((List<ChecklistItem>) -> List<ChecklistItem>) -> Unit,
    focusItemId: Long?,
    onFocusItem: (Long?) -> Unit,
    scrollState: ScrollState,
    viewport: Rect,
    noteBackground: Color
) {
    fun addItem(afterId: Long?) {
        val newItem = ChecklistItem("")
        onUpdate { it.withItemAfter(afterId, newItem) }
        onFocusItem(newItem.id)
    }

    val drag = remember { ChecklistDrag() }
    SideEffect { drag.items = items }
    val draggedIds = remember(items, drag.itemId) { drag.itemId?.let(items::idsMovingWith).orEmpty() }

    // Each time the dragged rows pass the middle of their neighbour, the two change places
    fun reorderIfNeeded() {
        val id = drag.itemId ?: return
        while (true) {
            val down = drag.offset > 0
            val neighbour = drag.items.rowsSwappedByMove(id, down) ?: return
            val neighbourHeight = neighbour.sumOf { drag.rowHeights[drag.items[it].id] ?: 0 }
            if (neighbourHeight == 0 || abs(drag.offset) < neighbourHeight / 2f) return
            drag.items = drag.items.moved(id, down)
            onUpdate { it.moved(id, down) }
            // The rows are one place further now, so they need less offset to stay under the finger
            drag.offset += if (down) -neighbourHeight else neighbourHeight
        }
    }

    // While the finger is held near the top or bottom edge, the note scrolls
    val currentViewport by rememberUpdatedState(viewport)
    val edgeZone = with(LocalDensity.current) { AUTO_SCROLL_ZONE.toPx() }
    val maxScrollStep = with(LocalDensity.current) { AUTO_SCROLL_STEP.toPx() }
    LaunchedEffect(drag.itemId) {
        if (drag.itemId == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val y = drag.pointerY
            // 0 away from the edges, growing to -1 or 1 at the very edge
            val pull = when {
                y < currentViewport.top + edgeZone -> (y - (currentViewport.top + edgeZone)) / edgeZone
                y > currentViewport.bottom - edgeZone -> (y - (currentViewport.bottom - edgeZone)) / edgeZone
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (pull != 0f) {
                // The list moved under the finger; the dragged rows keep their place on screen
                drag.offset += scrollState.scrollBy(pull * maxScrollStep)
                reorderIfNeeded()
            }
        }
    }

    Column {
        items.forEachIndexed { index, item ->
            key(item.id) {
                ChecklistRow(
                    item = item,
                    // The first item has nothing above it to go under
                    canIndent = index > 0,
                    requestFocus = item.id == focusItemId,
                    onFocused = { onFocusItem(null) },
                    onTextChange = { text ->
                        onUpdate { list -> list.map { if (it.id == item.id) it.copy(text = text) else it } }
                    },
                    onCheckedChange = { checked -> onUpdate { it.withChecked(item.id, checked) } },
                    onChildChange = { isChild -> onUpdate { it.withChild(item.id, isChild) } },
                    onNext = {
                        // Enter on an empty sub-item ends the sub-list instead of adding another one
                        if (item.isChild && item.text.isBlank()) onUpdate { it.withChild(item.id, false) }
                        else addItem(afterId = item.id)
                    },
                    onRemove = { onUpdate { it.without(item.id) } },
                    isDragged = item.id in draggedIds,
                    dragOffset = { drag.offset },
                    draggedBackground = noteBackground,
                    onDragStart = { pointerY ->
                        drag.itemId = item.id
                        drag.offset = 0f
                        drag.pointerY = pointerY
                    },
                    onDrag = { amount, pointerY ->
                        drag.offset += amount
                        drag.pointerY = pointerY
                        reorderIfNeeded()
                    },
                    onDragEnd = {
                        drag.itemId = null
                        drag.offset = 0f
                    },
                    onMove = { down -> onUpdate { it.moved(item.id, down) } },
                    onHeightChange = { drag.rowHeights[item.id] = it }
                )
            }
        }
        TextButton(onClick = { addItem(afterId = null) }) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add item")
        }
    }
}

@Composable
private fun ChecklistRow(
    item: ChecklistItem,
    canIndent: Boolean,
    requestFocus: Boolean,
    onFocused: () -> Unit,
    onTextChange: (String) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onChildChange: (Boolean) -> Unit,
    onNext: () -> Unit,
    onRemove: () -> Unit,
    isDragged: Boolean,
    // Read while drawing, so following the finger doesn't rebuild the row
    dragOffset: () -> Float,
    draggedBackground: Color,
    onDragStart: (pointerY: Float) -> Unit,
    onDrag: (amount: Float, pointerY: Float) -> Unit,
    onDragEnd: () -> Unit,
    onMove: (down: Boolean) -> Unit,
    onHeightChange: (Int) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
            onFocused()
        }
    }

    // Every line gets the full line height, so the first line can be centered on the checkbox
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        textDecoration = if (item.checked) TextDecoration.LineThrough else null,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    )
    val firstLinePadding = with(LocalDensity.current) {
        ((CHECKBOX_SIZE - textStyle.lineHeight.toDp()) / 2).coerceAtLeast(0.dp)
    }

    // While dragged, the row is lifted above the others and follows the finger
    val draggedLook = if (isDragged) {
        val shape = RoundedCornerShape(12.dp)
        Modifier
            .zIndex(1f)
            .graphicsLayer { translationY = dragOffset() }
            .shadow(6.dp, shape)
            .background(draggedBackground, shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
    } else Modifier

    // Top-aligned, so long items can wrap onto as many lines as they need
    Row(
        modifier = draggedLook
            .onSizeChanged { onHeightChange(it.height) }
            .padding(start = if (item.isChild) SUB_ITEM_INDENT else 0.dp),
        verticalAlignment = Alignment.Top
    ) {
        DragHandle(onDragStart = onDragStart, onDrag = onDrag, onDragEnd = onDragEnd, onMove = onMove)
        Checkbox(checked = item.checked, onCheckedChange = onCheckedChange, colors = greyCheckboxColors())
        PlainTextField(
            value = item.text,
            onValueChange = { newText ->
                // Enter moves on to the next item; line breaks in pasted text become spaces
                if (newText.length == item.text.length + 1 && '\n' in newText) onNext()
                else onTextChange(newText.replace('\n', ' '))
            },
            placeholder = "List item",
            textStyle = textStyle,
            textColor = if (item.checked) checkedTextColor() else MaterialTheme.colorScheme.onSurface,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = firstLinePadding)
                .focusRequester(focusRequester)
        )
        if (item.isChild || canIndent) {
            IconButton(
                onClick = { onChildChange(!item.isChild) },
                modifier = Modifier
                    .padding(top = (CHECKBOX_SIZE - ROW_BUTTON_SIZE) / 2)
                    .size(ROW_BUTTON_SIZE)
            ) {
                Icon(
                    imageVector = if (item.isChild) Icons.AutoMirrored.Filled.KeyboardArrowLeft
                    else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (item.isChild) "Make main item" else "Make sub-item",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier
                .padding(top = (CHECKBOX_SIZE - ROW_BUTTON_SIZE) / 2)
                .size(ROW_BUTTON_SIZE)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove item",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// The six dots in front of a row: drag them to move the row up or down
@Composable
private fun DragHandle(
    onDragStart: (pointerY: Float) -> Unit,
    onDrag: (amount: Float, pointerY: Float) -> Unit,
    onDragEnd: () -> Unit,
    onMove: (down: Boolean) -> Unit
) {
    // The gesture below outlives recompositions, so it calls the latest callbacks through these
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnMove by rememberUpdatedState(onMove)
    val coordinates = remember { Ref<LayoutCoordinates>() }

    Box(
        modifier = Modifier
            .size(width = DRAG_HANDLE_WIDTH, height = CHECKBOX_SIZE)
            .onGloballyPositioned { coordinates.value = it }
            .pointerInput(Unit) {
                // Where the finger is on screen, also while the row itself is moving
                fun screenY(position: Offset): Float =
                    coordinates.value?.takeIf { it.isAttached }?.localToRoot(position)?.y ?: Float.NaN
                detectDragGestures(
                    onDragStart = { currentOnDragStart(screenY(it)) },
                    onDrag = { change, amount ->
                        change.consume()
                        currentOnDrag(amount.y, screenY(change.position))
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() }
                )
            }
            .semantics {
                contentDescription = "Move item"
                // Dragging isn't possible with a screen reader
                customActions = listOf(
                    CustomAccessibilityAction("Move up") { currentOnMove(false); true },
                    CustomAccessibilityAction("Move down") { currentOnMove(true); true }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = DragHandleIcon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

private val SUB_ITEM_INDENT = 28.dp
private val DRAG_HANDLE_WIDTH = 24.dp

// A checkbox takes up this much, including its touch area; the row's other parts are centered on it
private val CHECKBOX_SIZE = 48.dp
private val ROW_BUTTON_SIZE = 40.dp

// Dragging within this distance of the note's top or bottom edge scrolls it,
// by up to this much per frame at the very edge
private val AUTO_SCROLL_ZONE = 64.dp
private val AUTO_SCROLL_STEP = 7.dp

// Borderless text field with a placeholder, so the note reads like a page
@Composable
private fun PlainTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = textStyle.copy(color = textColor),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier,
        decorationBox = { innerTextField ->
            Box {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                innerTextField()
            }
        }
    )
}

@Composable
private fun ColorPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NOTE_COLORS.forEachIndexed { index, option ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(noteColor(index, default = MaterialTheme.colorScheme.surface))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        shape = CircleShape
                    )
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(index) })
                    .semantics { contentDescription = option.name },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
