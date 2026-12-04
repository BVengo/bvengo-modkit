package dev.bvengo.modkit.registry

/** Resolves selectors against the embedded stable release inventory, without network access. */
internal object MinecraftReleases {
    private val stableVersion = Regex("[0-9]+(?:\\.[0-9]+)+")
    private val comparison = Regex("(>=|<=|>|<|=)([0-9]+(?:\\.[0-9]+)+)")

    val available: List<String> = requireNotNull(
        javaClass.getResourceAsStream("/dev/bvengo/modkit/registry/minecraft/releases.txt"),
    ).bufferedReader().use { reader ->
        reader.readLines().filter(String::isNotBlank)
    }

    fun select(selector: String, path: String): List<String> {
        if (stableVersion.matches(selector)) {
            require(selector in available) { "$path selects unsupported stable Minecraft release $selector" }

            return listOf(selector)
        }

        val comparisons = selector.trim().split(Regex("\\s+")).map { token ->
            val match = requireNotNull(comparison.matchEntire(token)) {
                "$path needs a stable version or numeric comparisons, got $selector"
            }

            val operator = match.groupValues[1]
            val boundary = components(match.groupValues[2], path)

            operator to boundary
        }

        val selected = available.filter { version ->
            val candidate = components(version, path)

            comparisons.all { (operator, boundary) -> matches(candidate, operator, boundary) }
        }

        require(selected.isNotEmpty()) { "$path matches no embedded stable Minecraft releases: $selector" }

        return selected
    }

    fun targets(selectors: List<String>): List<String> {
        val selected = selectors.flatMap { select(it, "targets.minecraft") }

        require(selected.distinct().size == selected.size) { "targets.minecraft contains overlapping selections" }

        return selected
    }

    private fun components(version: String, path: String): List<Int> {
        return version.split('.').map { component ->
            requireNotNull(component.toIntOrNull()) { "$path contains an invalid version component: $version" }
        }
    }

    private fun matches(candidate: List<Int>, operator: String, boundary: List<Int>): Boolean {
        val componentCount = maxOf(candidate.size, boundary.size)
        val difference = (0 until componentCount).asSequence()
            .map { index ->
                val candidateComponent = candidate.getOrElse(index) { 0 }
                val boundaryComponent = boundary.getOrElse(index) { 0 }

                candidateComponent.compareTo(boundaryComponent)
            }
            .firstOrNull { it != 0 } ?: 0

        return when (operator) {
            ">=" -> difference >= 0
            "<=" -> difference <= 0
            ">" -> difference > 0
            "<" -> difference < 0
            "=" -> difference == 0
            else -> error("Unexpected comparison $operator")
        }
    }
}
