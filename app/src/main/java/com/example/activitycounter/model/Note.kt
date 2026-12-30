package com.example.activitycounter.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.concurrent.atomic.AtomicLong

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    // Plain text, or one "[ ] item" / "[x] item" line per checklist item (sub-items are indented)
    val content: String,
    val isChecklist: Boolean,
    // 0 = default, 1..7 = palette colors
    val colorIndex: Int,
    val isPinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

data class ChecklistItem(
    val text: String,
    val checked: Boolean = false,
    // A sub-item belongs to the nearest main item above it
    val isChild: Boolean = false,
    // Only used as a stable UI key while editing; not stored
    val id: Long = nextItemId.incrementAndGet()
)

private val nextItemId = AtomicLong()

private const val CHECKED_PREFIX = "[x] "
private const val UNCHECKED_PREFIX = "[ ] "
private const val CHILD_INDENT = "  "

fun parseChecklist(content: String): List<ChecklistItem> =
    if (content.isEmpty()) emptyList()
    else content.lines().map { rawLine ->
        val isChild = rawLine.startsWith(CHILD_INDENT + CHECKED_PREFIX) ||
            rawLine.startsWith(CHILD_INDENT + UNCHECKED_PREFIX)
        val line = if (isChild) rawLine.removePrefix(CHILD_INDENT) else rawLine
        when {
            line.startsWith(CHECKED_PREFIX) -> ChecklistItem(line.removePrefix(CHECKED_PREFIX), checked = true, isChild = isChild)
            line.startsWith(UNCHECKED_PREFIX) -> ChecklistItem(line.removePrefix(UNCHECKED_PREFIX), isChild = isChild)
            else -> ChecklistItem(line)
        }
    }.normalized()

fun serializeChecklist(items: List<ChecklistItem>): String =
    items.joinToString("\n") {
        (if (it.isChild) CHILD_INDENT else "") + (if (it.checked) CHECKED_PREFIX else UNCHECKED_PREFIX) + it.text
    }

// Keeps the list consistent; applied after every change to it:
// - a sub-item needs a main item above it, so the first item is always a main item
// - a main item that has sub-items is ticked exactly when all of them are
fun List<ChecklistItem>.normalized(): List<ChecklistItem> {
    if (isEmpty()) return this
    val result = toMutableList()
    if (result[0].isChild) result[0] = result[0].copy(isChild = false)
    for (index in result.indices) {
        if (result[index].isChild) continue
        val subItems = result.subItemsOf(index)
        if (subItems.isEmpty()) continue
        val allTicked = subItems.all { result[it].checked }
        if (result[index].checked != allTicked) result[index] = result[index].copy(checked = allTicked)
    }
    return result
}

// Positions of the sub-items under the main item at [mainIndex]
private fun List<ChecklistItem>.subItemsOf(mainIndex: Int): IntRange {
    var end = mainIndex + 1
    while (end < size && this[end].isChild) end++
    return mainIndex + 1 until end
}

// Ticking or unticking a main item does the same to all its sub-items. A sub-item changes on
// its own, and its main item follows: ticked once all its sub-items are, unticked otherwise.
fun List<ChecklistItem>.withChecked(id: Long, checked: Boolean): List<ChecklistItem> {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return this
    val result = toMutableList()
    result[index] = this[index].copy(checked = checked)
    if (!this[index].isChild) {
        for (i in subItemsOf(index)) result[i] = this[i].copy(checked = checked)
    }
    return result.normalized()
}

// Turns the item into a sub-item of the main item above it, or back into a main item
fun List<ChecklistItem>.withChild(id: Long, isChild: Boolean): List<ChecklistItem> =
    map { if (it.id == id) it.copy(isChild = isChild) else it }.normalized()

// Removing a main item keeps its sub-items, as main items
fun List<ChecklistItem>.without(id: Long): List<ChecklistItem> {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return this
    val result = toMutableList()
    if (!this[index].isChild) {
        for (i in subItemsOf(index)) result[i] = this[i].copy(isChild = false)
    }
    result.removeAt(index)
    return result.normalized()
}

// End (exclusive) of the rows that move together with the row at [index]:
// a main item takes its sub-items along, a sub-item moves alone
private fun List<ChecklistItem>.groupEnd(index: Int): Int {
    if (this[index].isChild) return index + 1
    val subItems = subItemsOf(index)
    return if (subItems.isEmpty()) index + 1 else subItems.last + 1
}

fun List<ChecklistItem>.idsMovingWith(id: Long): Set<Long> {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return emptySet()
    return subList(index, groupEnd(index)).mapTo(mutableSetOf()) { it.id }
}

// The rows the item [id] changes places with when it moves one step, or null if it can't move
// further. A main item swaps with the whole neighbouring group, so groups stay together.
// A sub-item moves one row at a time and joins whichever main item ends up above it; it can't
// go above the first row, which is always a main item.
fun List<ChecklistItem>.rowsSwappedByMove(id: Long, down: Boolean): IntRange? {
    val index = indexOfFirst { it.id == id }
    if (index < 0) return null
    val isChild = this[index].isChild
    val end = groupEnd(index)
    return when {
        down && end >= size -> null
        down -> if (isChild) end until end + 1 else end until groupEnd(end)
        isChild -> if (index > 1) index - 1 until index else null
        index == 0 -> null
        else -> (index - 1 downTo 0).first { !this[it].isChild } until index
    }
}

fun List<ChecklistItem>.moved(id: Long, down: Boolean): List<ChecklistItem> {
    val other = rowsSwappedByMove(id, down) ?: return this
    val index = indexOfFirst { it.id == id }
    val own = index until groupEnd(index)
    // The two ranges are next to each other; they change places
    val upper = if (down) own else other
    val lower = if (down) other else own
    val result = subList(0, upper.first) +
        subList(lower.first, lower.last + 1) +
        subList(upper.first, upper.last + 1) +
        subList(lower.last + 1, size)
    // A sub-item may have changed groups
    return result.normalized()
}

// Adds [newItem] below the item [afterId], or at the end. It becomes a sub-item when added
// below a sub-item, or below a main item that already has sub-items.
fun List<ChecklistItem>.withItemAfter(afterId: Long?, newItem: ChecklistItem): List<ChecklistItem> {
    val index = indexOfFirst { it.id == afterId }
    if (index < 0) return this + newItem.copy(isChild = false)
    val joinsSubItems = this[index].isChild || getOrNull(index + 1)?.isChild == true
    return toMutableList().apply { add(index + 1, newItem.copy(isChild = joinsSubItems)) }.normalized()
}

// The note being edited. Text and checklist content are kept separately so switching type is lossless
// until the note is saved.
data class NoteDraft(
    val title: String = "",
    val text: String = "",
    val isChecklist: Boolean = false,
    val items: List<ChecklistItem> = emptyList(),
    val colorIndex: Int = 0,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isBlank: Boolean
        get() = title.isBlank() && if (isChecklist) items.all { it.text.isBlank() } else text.isBlank()

    // Text becomes one item per non-blank line; a checklist becomes one line per item.
    // Indented lines and sub-items turn into each other.
    fun withChecklist(checklist: Boolean): NoteDraft = when {
        checklist == isChecklist -> this
        checklist -> copy(
            isChecklist = true,
            items = text.lines().filter { it.isNotBlank() }
                .map { ChecklistItem(it.trim(), isChild = it.first().isWhitespace()) }
                .normalized()
                .ifEmpty { listOf(ChecklistItem("")) }
        )
        else -> copy(
            isChecklist = false,
            text = items.filter { it.text.isNotBlank() }
                .joinToString("\n") { (if (it.isChild) CHILD_INDENT else "") + it.text }
        )
    }

    fun toNote(id: Int, updatedAt: Long) = Note(
        id = id,
        title = title.trim(),
        content = if (isChecklist) serializeChecklist(items.filter { it.text.isNotBlank() }.normalized())
        else text.trimEnd(),
        isChecklist = isChecklist,
        colorIndex = colorIndex,
        isPinned = isPinned,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun from(note: Note) = NoteDraft(
            title = note.title,
            text = if (note.isChecklist) "" else note.content,
            isChecklist = note.isChecklist,
            items = if (note.isChecklist) parseChecklist(note.content) else emptyList(),
            colorIndex = note.colorIndex,
            isPinned = note.isPinned,
            createdAt = note.createdAt
        )
    }
}
