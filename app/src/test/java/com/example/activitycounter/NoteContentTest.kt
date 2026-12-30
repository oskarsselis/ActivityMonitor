package com.example.activitycounter

import com.example.activitycounter.model.ChecklistItem
import com.example.activitycounter.model.Note
import com.example.activitycounter.model.NoteDraft
import com.example.activitycounter.model.idsMovingWith
import com.example.activitycounter.model.moved
import com.example.activitycounter.model.parseChecklist
import com.example.activitycounter.model.rowsSwappedByMove
import com.example.activitycounter.model.serializeChecklist
import com.example.activitycounter.model.withChecked
import com.example.activitycounter.model.withChild
import com.example.activitycounter.model.withItemAfter
import com.example.activitycounter.model.without
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteContentTest {
    private fun List<ChecklistItem>.view() = map { it.text to it.checked }

    @Test
    fun checklist_roundTripsThroughContent() {
        val items = listOf(ChecklistItem("Milk"), ChecklistItem("Eggs", checked = true), ChecklistItem("[x] literal"))
        val content = serializeChecklist(items)
        assertEquals("[ ] Milk\n[x] Eggs\n[ ] [x] literal", content)
        assertEquals(items.view(), parseChecklist(content).view())
    }

    @Test
    fun parseChecklist_handlesEmptyAndUnprefixedLines() {
        assertEquals(emptyList<Pair<String, Boolean>>(), parseChecklist("").view())
        assertEquals(listOf("plain line" to false), parseChecklist("plain line").view())
    }

    @Test
    fun textToChecklist_makesOneItemPerNonBlankLine() {
        val draft = NoteDraft(text = "Milk\n\nEggs  \n").withChecklist(true)
        assertTrue(draft.isChecklist)
        assertEquals(listOf("Milk" to false, "Eggs" to false), draft.items.view())
        assertTrue(draft.items.none { it.isChild })
    }

    // text, checked, isChild
    private fun List<ChecklistItem>.tree() = map { Triple(it.text, it.checked, it.isChild) }

    private fun item(text: String, checked: Boolean = false, child: Boolean = false) =
        ChecklistItem(text, checked = checked, isChild = child)

    @Test
    fun subItems_roundTripThroughContent() {
        val items = listOf(item("Option A"), item("1", child = true), item("2", checked = true, child = true), item("Option B"))
        val content = serializeChecklist(items)
        assertEquals("[ ] Option A\n  [ ] 1\n  [x] 2\n[ ] Option B", content)
        assertEquals(items.tree(), parseChecklist(content).tree())
    }

    @Test
    fun firstItemIsNeverASubItem() {
        assertEquals(listOf(Triple("1", false, false)), parseChecklist("  [ ] 1").tree())
    }

    @Test
    fun tickingMainItem_ticksAndUnticksItsSubItems() {
        val a = item("A")
        val list = listOf(a, item("a1", child = true), item("a2", child = true), item("B"), item("b1", child = true))

        val ticked = list.withChecked(a.id, true)
        assertEquals(listOf(true, true, true, false, false), ticked.map { it.checked })

        val unticked = ticked.withChecked(a.id, false)
        assertEquals(listOf(false, false, false, false, false), unticked.map { it.checked })
    }

    @Test
    fun mainItemFollowsItsSubItems_tickedOnlyWhenAllOfThemAre() {
        val a1 = item("a1", child = true)
        val a2 = item("a2", child = true)
        val list = listOf(item("A"), a1, a2, item("B"))

        // One of two ticked: the main item stays open
        val oneTicked = list.withChecked(a1.id, true)
        assertEquals(listOf(false, true, false, false), oneTicked.map { it.checked })

        // The last one ticked: the main item ticks itself
        val allTicked = oneTicked.withChecked(a2.id, true)
        assertEquals(listOf(true, true, true, false), allTicked.map { it.checked })

        // One unticked again: so is the main item
        assertEquals(listOf(false, true, false, false), allTicked.withChecked(a2.id, false).map { it.checked })
    }

    @Test
    fun mainItemWithoutSubItems_keepsItsOwnTick() {
        val b = item("B")
        val list = listOf(item("A"), item("a1", child = true), b)
        assertEquals(listOf(false, false, true), list.withChecked(b.id, true).map { it.checked })
    }

    @Test
    fun mainItemFollowsItsSubItems_alsoWhenTheListIsRearranged() {
        val a = item("A", checked = true)
        val a1 = item("a1", checked = true, child = true)
        val open = item("open")
        val done = listOf(a, a1)

        // A new, unticked sub-item: the main item is no longer done
        val added = done.withItemAfter(a1.id, item(""))
        assertEquals(listOf(false, true, false), added.map { it.checked })
        // Removed again: done
        assertEquals(listOf(true, true), added.without(added.last().id).map { it.checked })

        // An unticked item indented under it, then moved back out
        val indented = (done + open).withChild(open.id, true)
        assertEquals(listOf(false, true, false), indented.map { it.checked })
        assertEquals(listOf(true, true, false), indented.withChild(open.id, false).map { it.checked })

        // An unticked sub-item dragged from another main item into this one
        val b = item("B")
        val b1 = item("b1", child = true)
        val dragged = listOf(a, a1, b, b1).moved(b1.id, down = false)
        assertEquals("A a1 b1 B", dragged.names())
        assertEquals(listOf(false, true, false, false), dragged.map { it.checked })
    }

    @Test
    fun savedChecklist_isBroughtInLineWhenOpened_andWhenBlankItemsAreDropped() {
        // Saved by an older version: main item open although all its sub-items are ticked
        assertEquals(listOf(true, true, true), parseChecklist("[ ] A\n  [x] a1\n  [x] a2").map { it.checked })

        // The only open sub-item is blank, so it isn't saved; what's left is all ticked
        val note = NoteDraft(
            isChecklist = true,
            items = listOf(item("A"), item("a1", checked = true, child = true), item(" ", child = true))
        ).toNote(id = 1, updatedAt = 0L)
        assertEquals("[x] A\n  [x] a1", note.content)
    }

    @Test
    fun withChild_indentsAndOutdents() {
        val first = item("A")
        val second = item("B")
        val list = listOf(first, second)
        assertEquals(listOf(false, true), list.withChild(second.id, true).map { it.isChild })
        // The first item has nothing above it to belong to
        assertEquals(listOf(false, false), list.withChild(first.id, true).map { it.isChild })
        assertEquals(listOf(false, false), list.withChild(second.id, true).withChild(second.id, false).map { it.isChild })
    }

    @Test
    fun removingMainItem_keepsItsSubItemsAsMainItems() {
        val a = item("A")
        val b = item("B")
        val list = listOf(a, item("a1", child = true), b, item("b1", child = true), item("b2", child = true))

        assertEquals(
            listOf(Triple("A", false, false), Triple("a1", false, true), Triple("b1", false, false), Triple("b2", false, false)),
            list.without(b.id).tree()
        )
        assertEquals(listOf("a1", "B", "b1", "b2"), list.without(a.id).map { it.text })
        assertFalse(list.without(a.id).first().isChild)
    }

    @Test
    fun newItem_joinsSubItemsWhenAddedAmongThem() {
        val a = item("A")
        val a1 = item("a1", child = true)
        val b = item("B")
        val list = listOf(a, a1, b)

        // Below a sub-item, and below a main item that has sub-items: a new sub-item
        assertEquals(listOf("A", "a1", "new", "B"), list.withItemAfter(a1.id, item("new")).map { it.text })
        assertTrue(list.withItemAfter(a1.id, item("new"))[2].isChild)
        assertTrue(list.withItemAfter(a.id, item("new"))[1].isChild)
        // Below a main item without sub-items, or at the end: a main item
        assertFalse(list.withItemAfter(b.id, item("new"))[3].isChild)
        assertFalse(list.withItemAfter(null, item("new", child = true)).last().isChild)
    }

    // "A a1 a2 B b1 C": lower-case names are sub-items
    private fun checklist(vararg names: String) = names.map { item(it, child = it.first().isLowerCase()) }

    private fun List<ChecklistItem>.names() = joinToString(" ") { it.text }

    private fun List<ChecklistItem>.id(name: String) = first { it.text == name }.id

    @Test
    fun movingMainItem_takesItsSubItemsAndSwapsWithTheWholeNeighbourGroup() {
        val list = checklist("A", "a1", "a2", "B", "b1", "C")

        assertEquals("B b1 A a1 a2 C", list.moved(list.id("A"), down = true).names())
        assertEquals("B b1 A a1 a2 C", list.moved(list.id("B"), down = false).names())
        assertEquals("A a1 a2 C B b1", list.moved(list.id("B"), down = true).names())
        assertEquals(setOf("B", "b1"), list.idsMovingWith(list.id("B")).map { id -> list.first { it.id == id }.text }.toSet())
    }

    @Test
    fun movingMainItem_stopsAtTheEnds() {
        val list = checklist("A", "a1", "B")
        assertEquals(list, list.moved(list.id("A"), down = false))
        assertEquals(list, list.moved(list.id("B"), down = true))
    }

    @Test
    fun movingSubItem_goesOneRowAtATime_andCanChangeMainItem() {
        val list = checklist("A", "a1", "a2", "B", "b1")

        assertEquals("A a2 a1 B b1", list.moved(list.id("a1"), down = true).names())
        // Past the next main item: now the first sub-item of B
        assertEquals("A a1 B a2 b1", list.moved(list.id("a2"), down = true).names())
        // Up past its main item: now the last sub-item of A
        assertEquals("A a1 a2 b1 B", list.moved(list.id("b1"), down = false).names())
        assertEquals(setOf(list.id("a1")), list.idsMovingWith(list.id("a1")))
        // Every moved sub-item is still a sub-item
        assertTrue(list.moved(list.id("a2"), down = true).first { it.text == "a2" }.isChild)
    }

    @Test
    fun movingSubItem_stopsBelowTheFirstRowAndAtTheEnd() {
        val list = checklist("A", "a1", "a2")
        assertEquals(list, list.moved(list.id("a1"), down = false))
        assertEquals(list, list.moved(list.id("a2"), down = true))
        assertEquals(null, list.rowsSwappedByMove(list.id("a1"), down = false))
    }

    @Test
    fun rowsSwappedByMove_tellsWhichRowsAreJumped() {
        val list = checklist("A", "a1", "a2", "B", "b1", "C")
        assertEquals(3..4, list.rowsSwappedByMove(list.id("A"), down = true))
        assertEquals(0..2, list.rowsSwappedByMove(list.id("B"), down = false))
        assertEquals(3..3, list.rowsSwappedByMove(list.id("a2"), down = true))
        assertEquals(null, list.rowsSwappedByMove(list.id("C"), down = true))
    }

    @Test
    fun indentedTextAndSubItems_convertBothWays() {
        val draft = NoteDraft(text = "Option A\n  1\n  2\nOption B").withChecklist(true)
        assertEquals(
            listOf(Triple("Option A", false, false), Triple("1", false, true), Triple("2", false, true), Triple("Option B", false, false)),
            draft.items.tree()
        )
        assertEquals("Option A\n  1\n  2\nOption B", draft.withChecklist(false).text)
    }

    @Test
    fun toNote_blankMainItemDropped_firstRemainingItemBecomesMain() {
        val note = NoteDraft(
            isChecklist = true,
            items = listOf(item(" "), item("orphan", child = true), item("next", child = true))
        ).toNote(id = 1, updatedAt = 0L)
        assertEquals("[ ] orphan\n  [ ] next", note.content)
    }

    @Test
    fun emptyTextToChecklist_startsWithOneEmptyItem() {
        assertEquals(listOf("" to false), NoteDraft().withChecklist(true).items.view())
    }

    @Test
    fun checklistToText_joinsItemsAndDropsBlanks() {
        val draft = NoteDraft(
            isChecklist = true,
            items = listOf(ChecklistItem("Milk", checked = true), ChecklistItem(" "), ChecklistItem("Eggs"))
        ).withChecklist(false)
        assertFalse(draft.isChecklist)
        assertEquals("Milk\nEggs", draft.text)
    }

    @Test
    fun isBlank_looksAtTitleAndActiveContentOnly() {
        assertTrue(NoteDraft().isBlank)
        assertTrue(NoteDraft(isChecklist = true, items = listOf(ChecklistItem("  "))).isBlank)
        // Leftover text from before switching to checklist doesn't count
        assertTrue(NoteDraft(text = "old", isChecklist = true).isBlank)
        assertFalse(NoteDraft(title = "Shopping").isBlank)
        assertFalse(NoteDraft(text = "x").isBlank)
    }

    @Test
    fun noteRoundTrip_keepsEverything() {
        val draft = NoteDraft(
            title = "Groceries",
            isChecklist = true,
            items = listOf(ChecklistItem("Milk"), ChecklistItem("Eggs", checked = true)),
            colorIndex = 3,
            isPinned = true,
            createdAt = 1000L
        )
        val note = draft.toNote(id = 7, updatedAt = 2000L)
        assertEquals(
            Note(7, "Groceries", "[ ] Milk\n[x] Eggs", true, 3, true, 1000L, 2000L),
            note
        )

        val reopened = NoteDraft.from(note)
        assertEquals(draft.title, reopened.title)
        assertEquals(draft.items.view(), reopened.items.view())
        assertEquals(draft.colorIndex, reopened.colorIndex)
        assertEquals(draft.isPinned, reopened.isPinned)
        assertEquals(draft.createdAt, reopened.createdAt)
    }

    @Test
    fun toNote_dropsBlankItemsAndTrims() {
        val note = NoteDraft(
            title = "  Trip  ",
            isChecklist = true,
            items = listOf(ChecklistItem("Passport"), ChecklistItem(""))
        ).toNote(id = 1, updatedAt = 0L)
        assertEquals("Trip", note.title)
        assertEquals("[ ] Passport", note.content)
    }
}
