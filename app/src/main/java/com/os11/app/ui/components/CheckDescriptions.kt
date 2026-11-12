package com.os11.app.ui.components

/** What a task's check circle says to a screen reader: the action a tap does, with the task's name. */
fun doneDescription(title: String, isDone: Boolean): String = if (isDone) "Mark $title not done" else "Mark $title done"

/** What a selection circle says to a screen reader while a list is in selection mode. */
fun selectDescription(title: String, isSelected: Boolean): String =
    if (isSelected) "Deselect $title" else "Select $title"
