package app.infinityreader.core

data class CommentRow(
    val node: CommentNode,
    val isCollapsed: Boolean,
    /** Replies hidden under a collapsed comment. */
    val hiddenCount: Int,
)

/** Pure functions over a comment tree. Lists use [CommentRow] so scrolling never walks the tree. */
object CommentTree {

    fun flatten(nodes: List<CommentNode>, collapsed: Set<String> = emptySet()): List<CommentRow> {
        val out = ArrayList<CommentRow>()
        // An explicit stack: a very deep reply chain must not overflow the call stack.
        val stack = ArrayDeque<CommentNode>()
        nodes.asReversed().forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val n = stack.removeLast()
            val shut = n is Comment && n.id in collapsed
            out += CommentRow(n, shut, if (shut) countReplies(n as Comment) else 0)
            if (n is Comment && !shut) n.replies.asReversed().forEach(stack::addLast)
        }
        return out
    }

    fun countReplies(c: Comment): Int {
        var total = 0
        val stack = ArrayDeque<CommentNode>(c.replies)
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is Comment -> { total++; stack.addAll(n.replies) }
                is MoreComments -> total += n.count
            }
        }
        return total
    }

    /** Index of the next top-level comment after [index], or null at the end. */
    fun nextTopLevel(rows: List<CommentRow>, index: Int): Int? =
        ((index + 1).coerceAtLeast(0) until rows.size).firstOrNull { rows[it].node.depth == 0 && rows[it].node is Comment }

    fun previousTopLevel(rows: List<CommentRow>, index: Int): Int? =
        (index - 1).coerceAtMost(rows.lastIndex).downTo(0).firstOrNull { rows[it].node.depth == 0 && rows[it].node is Comment }

    fun parentIndex(rows: List<CommentRow>, index: Int): Int? {
        val depth = rows.getOrNull(index)?.node?.depth ?: return null
        if (depth == 0) return null
        return (index - 1).downTo(0).firstOrNull { rows[it].node.depth == depth - 1 }
    }

    /** Ids of matching comments, in reading order. */
    fun search(nodes: List<CommentNode>, query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return flatten(nodes).mapNotNull { r ->
            (r.node as? Comment)?.takeIf { it.body.contains(q, true) || it.author.contains(q, true) }?.id
        }
    }

    /** Every collapsed ancestor of [id], so a search hit inside a closed thread can be revealed. */
    fun ancestors(nodes: List<CommentNode>, id: String): List<String> {
        val parents = HashMap<String, String?>()
        flatten(nodes).forEach { (n) ->
            if (n is Comment) parents[n.id] = n.parentId
            if (n is MoreComments) parents[n.id] = n.parentId
        }
        val out = ArrayList<String>()
        var at = parents[id]
        while (at != null && at in parents && at !in out) { out += at; at = parents[at] }
        return out
    }

    fun topLevelIds(nodes: List<CommentNode>): Set<String> = nodes.filterIsInstance<Comment>().map { it.id }.toSet()

    fun sort(nodes: List<CommentNode>, by: CommentSort): List<CommentNode> {
        val order: Comparator<Comment> = when (by) {
            CommentSort.NEW -> compareByDescending { it.createdAt }
            CommentSort.OLD -> compareBy { it.createdAt }
            CommentSort.TOP -> compareByDescending { it.score ?: 0 }
            CommentSort.CONTROVERSIAL -> compareBy { kotlin.math.abs(it.score ?: 0) }
            CommentSort.BEST -> return nodes
        }
        val pinnedFirst = compareByDescending<Comment> { it.isPinned }.then(order)
        return nodes.filterIsInstance<Comment>().sortedWith(pinnedFirst).map { it.copy(replies = sort(it.replies, by)) } +
            nodes.filterIsInstance<MoreComments>()
    }
}
