package com.command.data

/** Strategies to resolve scheduling conflicts between overlapping missions. */
enum class ConflictStrategy {
    /** Keep both events concurrently. */
    COINCIDE,
    /** Blend both tasks into a combined multi-objective sprint. */
    BLEND,
    /** Split the time block in half between the tasks. */
    BREAK,
    /** Shift the secondary task to start immediately after the primary finishes. */
    MOVE,
    /** Consolidate into a single merged mission. */
    MERGE,
}
