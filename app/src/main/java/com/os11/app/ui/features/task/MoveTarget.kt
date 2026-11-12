package com.os11.app.ui.features.task

import com.os11.app.service.area.AreaItem
import com.os11.app.service.project.ProjectItem

/** A place a task can be moved to. [areaId] and [projectId] are what the move writes. */
sealed interface MoveTarget {
    val label: String
    val areaId: String?
    val projectId: String?

    data object Inbox : MoveTarget {
        override val label = "Inbox"
        override val areaId: String? = null
        override val projectId: String? = null
    }

    data class Area(val id: String, val name: String) : MoveTarget {
        override val label get() = name
        override val areaId get() = id
        override val projectId: String? = null
    }

    /** [areaName] is the area the project sits in, used for search; null when it has none. */
    data class Project(val id: String, val name: String, override val areaId: String?, val areaName: String?) :
        MoveTarget {
        override val label get() = name
        override val projectId get() = id
    }
}

/** Builds and filters the Move to list. Pure, so it can be tested without a screen. */
object MoveTargets {
    private val HIDDEN_STATUSES = setOf("completed", "archived")

    /** Inbox first, then each area in order followed by its projects, then projects that have no area. */
    fun build(areas: List<AreaItem>, projects: List<ProjectItem>): List<MoveTarget> {
        val offered = projects.filter { it.status !in HIDDEN_STATUSES }.sortedBy { it.sortOrder }
        val areaIds = areas.map { it.id }.toSet()
        val result = mutableListOf<MoveTarget>(MoveTarget.Inbox)
        for (area in areas.sortedBy { it.sortOrder }) {
            result += MoveTarget.Area(area.id, area.name)
            offered.filter { it.areaId == area.id }.forEach {
                result += MoveTarget.Project(it.id, it.name, it.areaId, area.name)
            }
        }
        offered.filter { it.areaId == null || it.areaId !in areaIds }.forEach {
            result += MoveTarget.Project(it.id, it.name, it.areaId, null)
        }
        return result
    }

    /**
     * Keeps the targets whose name contains [query] (any case). Searching for an area's name also keeps that area's
     * projects, so the area and what is inside it stay together.
     */
    fun filter(targets: List<MoveTarget>, query: String): List<MoveTarget> {
        val q = query.trim()
        if (q.isEmpty()) return targets
        return targets.filter { target ->
            target.label.contains(q, ignoreCase = true) ||
                (target is MoveTarget.Project && target.areaName?.contains(q, ignoreCase = true) == true)
        }
    }
}
