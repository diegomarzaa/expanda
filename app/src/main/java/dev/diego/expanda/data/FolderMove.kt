package dev.diego.expanda.data

/** Works out which files to write when the user takes their snippets to another folder. */
internal object FolderMove {
    private const val SUBFOLDER = "expanda"

    /**
     * Files from [mine] to create in a folder that already holds [existing]. Nothing in the folder is replaced:
     * if a name is taken by different content, all of [mine] goes to a subfolder, so imports between
     * those files keep working. Files that are already there are not copied again.
     */
    fun filesToCopy(mine: List<EspansoSourceFile>, existing: List<EspansoSourceFile>): List<EspansoSourceFile> {
        val taken = existing.associate { it.relativePath to it.content }
        fun clashes(files: List<EspansoSourceFile>) =
            files.any { file -> taken[file.relativePath]?.let { it != file.content } == true }
        fun missing(files: List<EspansoSourceFile>) = files.filter { it.relativePath !in taken }

        // The empty starter file carries nothing worth adding next to someone's own files.
        val useful = if (existing.isEmpty()) mine else mine.filter { it.content != ExampleSnippets.emptyBaseContent() }
        if (!clashes(useful)) return missing(useful)

        // Files starting with _ only load through an import, so they always travel with the rest.
        val moving = useful.filter { taken[it.relativePath] != it.content || it.relativePath.substringAfterLast('/').startsWith('_') }
        return generateSequence(1) { it + 1 }
            .map { attempt -> if (attempt == 1) SUBFOLDER else "$SUBFOLDER-$attempt" }
            .map { folder -> moving.map { it.copy(relativePath = "$folder/${it.relativePath}") } }
            .first { !clashes(it) }
            .let(::missing)
    }
}
