package dev.loklifay.kitsu.ui.screens.playlists.components

import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleNode

/** Where a node sits in the condition tree: the child index at each level, outermost first. */
typealias RulePath = List<Int>

/** [removed] is what came out of [group], for an undo to put back at the same path. */
data class RuleRemoval(val group: SmartRuleGroup, val removed: SmartRuleNode)

/** Takes the node at [path] out; null when the path no longer leads anywhere. */
fun SmartRuleGroup.removeAt(path: RulePath): RuleRemoval? {
    val index = path.firstOrNull()?.takeIf { it in children.indices } ?: return null
    if (path.size == 1) {
        return RuleRemoval(copy(children = children.toMutableList().apply { removeAt(index) }), children[index])
    }
    val inner = (children[index] as? SmartRuleGroup)?.removeAt(path.drop(1))
    return inner?.let {
        RuleRemoval(copy(children = children.toMutableList().apply { set(index, it.group) }), it.removed)
    }
}

/** Puts [node] back at [path]; the tree may have changed, so a position past the end appends. */
fun SmartRuleGroup.insertAt(path: RulePath, node: SmartRuleNode): SmartRuleGroup {
    val index = path.firstOrNull() ?: return copy(children = children + node)
    val at = index.coerceIn(0, children.size)
    val nested = children.getOrNull(index) as? SmartRuleGroup
    return if (path.size == 1 || nested == null) {
        copy(children = children.toMutableList().apply { add(at, node) })
    } else {
        copy(children = children.toMutableList().apply { set(index, nested.insertAt(path.drop(1), node)) })
    }
}
