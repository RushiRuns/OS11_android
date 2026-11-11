package com.os11.domain.logic.okr

/** Computes every figure the goals screens show, in one pass over the data. */
object OkrCalculator {
    fun compute(
        objectives: List<OkrObjective>,
        keyResults: List<OkrKeyResult>,
        checkIns: List<OkrCheckIn>,
        habitLogs: List<OkrHabitLog>,
        tasks: List<WorkTask>,
        projects: List<WorkProject>,
        today: String,
    ): OkrMetrics {
        val index = OkrProgress.WorkIndex(tasks, projects)
        val objectivesById = objectives.associateBy { it.id }
        val rollups = HashMap<String, WorkRollup>()
        val habits = HashMap<String, HabitStats>()
        val krProgress = HashMap<String, Int>()

        for (kr in keyResults) {
            when (kr.kind) {
                KeyResultKind.WORK -> {
                    val rollup = OkrProgress.workRollup(kr.id, index)
                    rollups[kr.id] = rollup
                    krProgress[kr.id] = OkrProgress.keyResultProgress(kr, work = rollup)
                }
                KeyResultKind.HABIT -> {
                    val parent = objectivesById[kr.objectiveId]
                    val stats = OkrProgress.habitStats(
                        keyResult = kr,
                        logs = habitLogs,
                        periodStart = parent?.periodStart ?: today,
                        periodEnd = parent?.periodEnd ?: today,
                        today = today,
                    )
                    habits[kr.id] = stats
                    krProgress[kr.id] = OkrProgress.keyResultProgress(kr, habit = stats)
                }
                KeyResultKind.METRIC -> krProgress[kr.id] = OkrProgress.keyResultProgress(kr)
            }
        }

        val byObjective = keyResults.groupBy { it.objectiveId }
        val progress = HashMap<String, Int>()
        val health = HashMap<String, KeyResultStatus?>()
        val pace = HashMap<String, PaceResult>()
        val due = HashMap<String, DueResult>()
        val state = HashMap<String, ObjectiveListState?>()

        for (objective in objectives) {
            val krs = byObjective[objective.id].orEmpty()
            val p = OkrProgress.objectiveProgress(krs.map { it.id }, krProgress)
            val h = OkrStatus.objectiveHealth(krs)
            val pc = OkrStatus.paceState(objective, p, today)
            val d = OkrStatus.dueInfo(objective, krs, checkIns, today)
            progress[objective.id] = p
            health[objective.id] = h
            pace[objective.id] = pc
            due[objective.id] = d
            state[objective.id] = OkrStatus.objectiveListState(objective, h, pc.isBehindPace, d, today)
        }

        return OkrMetrics(rollups, habits, krProgress, progress, health, pace, due, state)
    }
}
