package kz.siva.app.feature.study

/** the editing moves of the note editor (components/views/notes.tsx Editor), pure so they can be tested */
object NoteEdit {
    private fun zoneOf(n: Note, b: Block): String = if (n.template == Template.CORNELL) b.zone ?: Zone.MAIN else Zone.MAIN

    /** the zones the editor shows: three for a Cornell note, one otherwise */
    fun zones(n: Note): List<String> = if (n.template == Template.CORNELL) Zone.ALL else listOf(Zone.MAIN)

    fun blocksOf(n: Note, zone: String): List<Block> = n.blocks.filter { zoneOf(n, it) == zone }

    fun updateBlock(n: Note, id: String, f: (Block) -> Block): Note = n.copy(blocks = n.blocks.map { if (it.id == id) f(it) else it })

    fun insertAfter(n: Note, afterId: String?, b: Block): Note {
        val i = if (afterId == null) -1 else n.blocks.indexOfFirst { it.id == afterId }
        if (i < 0) return n.copy(blocks = n.blocks + b)
        return n.copy(blocks = n.blocks.take(i + 1) + b + n.blocks.drop(i + 1))
    }

    /** a new empty block at the end of a zone */
    fun add(n: Note, type: String, zone: String): Pair<Note, Block> {
        val inZone = blocksOf(n, zone)
        val b = Notes.block(type, zone = if (n.template == Template.CORNELL) zone else null)
        return insertAfter(n, inZone.lastOrNull()?.id, b) to b
    }

    /** the block to put the cursor in after removing `id`: the previous one of the same zone, or null */
    fun focusAfterRemove(n: Note, id: String): String? {
        val i = n.blocks.indexOfFirst { it.id == id }
        val b = n.blocks.getOrNull(i) ?: return null
        return n.blocks.take(i).lastOrNull { zoneOf(n, it) == zoneOf(n, b) }?.id
    }

    fun remove(n: Note, id: String): Note = n.copy(blocks = n.blocks.filter { it.id != id })

    /** swap with the neighbour of the same zone in the direction (-1 up, +1 down); no neighbour = no change */
    fun move(n: Note, id: String, dir: Int): Note {
        val i = n.blocks.indexOfFirst { it.id == id }
        if (i < 0) return n
        var j = i + dir
        while (j >= 0 && j < n.blocks.size && zoneOf(n, n.blocks[j]) != zoneOf(n, n.blocks[i])) j += dir
        if (j < 0 || j >= n.blocks.size) return n
        val out = n.blocks.toMutableList()
        val t = out[i]; out[i] = out[j]; out[j] = t
        return n.copy(blocks = out)
    }

    /** change the type of a block; indent only survives on list and checklist items */
    fun setType(n: Note, id: String, type: String): Note = updateBlock(n, id) {
        it.copy(t = type, indent = it.indent && (type == BlockType.LI || type == BlockType.TODO))
    }

    /** Enter on a heading, list item or checklist item: a new block after it. An empty list item ends the list instead
        (un-indents, or becomes text). Returns the note and the id of the block to put the cursor in (null = stay). */
    fun enter(n: Note, id: String): Pair<Note, String?> {
        val b = n.blocks.firstOrNull { it.id == id } ?: return n to null
        val listy = b.t == BlockType.LI || b.t == BlockType.TODO
        if (listy && b.text.isBlank()) {
            return if (b.indent) updateBlock(n, id) { it.copy(indent = false) } to null
            else updateBlock(n, id) { it.copy(t = BlockType.P, checked = false) } to null
        }
        val nb = Notes.block(if (b.t == BlockType.H) BlockType.P else b.t, indent = b.indent, zone = b.zone)
        return insertAfter(n, id, nb) to nb.id
    }

    /** the text a block takes after typing: Enter on a heading or list item is the key, not a character */
    fun keepsNewline(b: Block): Boolean = !(b.t == BlockType.H || b.t == BlockType.LI || b.t == BlockType.TODO)
}
