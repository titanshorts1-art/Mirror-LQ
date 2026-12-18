package com.mirrordiscipline.tracker.engine

data class BackupData(
    val prefs: PrefsConfig,
    val collections: List<CollectionConfig>,
    val apps: List<AppConfig>,
    val messages: List<MessageConfig>,
)

/** Turns the whole configuration into text and back. Reading never trusts the input. */
object BackupCodec {
    const val FORMAT = "mirror-backup"
    const val VERSION = 1

    fun encode(b: BackupData): String = MiniJson.encode(
        mapOf(
            "format" to FORMAT, "version" to VERSION,
            "settings" to mapOf(
                "masterEnabled" to b.prefs.masterEnabled, "quietEnabled" to b.prefs.quietEnabled,
                "quietStartMinute" to b.prefs.quietStartMinute, "quietEndMinute" to b.prefs.quietEndMinute,
            ),
            "collections" to b.collections.map {
                mapOf("id" to it.id, "name" to it.name, "mode" to it.mode.name, "sortOrder" to it.sortOrder)
            },
            "apps" to b.apps.map {
                mapOf(
                    "packageName" to it.packageName, "label" to it.label, "collectionId" to it.collectionId,
                    "enabled" to it.enabled, "thresholdMinutes" to it.thresholdMinutes,
                    "repeatEnabled" to it.repeatEnabled, "repeatIntervalMinutes" to it.repeatIntervalMinutes,
                    "maxPerVisit" to it.maxPerVisit, "cooldownMinutes" to it.cooldownMinutes,
                    "resetAfterSeconds" to it.resetAfterSeconds,
                )
            },
            "messages" to b.messages.map {
                mapOf(
                    "id" to it.id, "collectionId" to it.collectionId, "text" to it.text,
                    "enabled" to it.enabled, "createdAt" to it.createdAt,
                )
            },
        )
    )

    /** Returns the data, or a message saying what is wrong. Nothing is applied on failure. */
    fun decode(text: String): Result<BackupData> = try {
        Result.success(read(text.trim()))
    } catch (e: MiniJson.JsonError) {
        Result.failure(e)
    }

    private fun bad(msg: String): Nothing = throw MiniJson.JsonError(msg)

    @Suppress("UNCHECKED_CAST")
    private fun map(v: Any?, what: String): Map<String, Any?> = v as? Map<String, Any?> ?: bad("$what is missing or wrong")
    private fun list(v: Any?, what: String): List<Any?> = v as? List<Any?> ?: bad("$what is missing or wrong")
    private fun str(m: Map<String, Any?>, k: String): String = m[k] as? String ?: bad("'$k' is missing or wrong")
    private fun long(m: Map<String, Any?>, k: String): Long = m[k] as? Long ?: bad("'$k' is missing or wrong")
    private fun int(m: Map<String, Any?>, k: String): Int = long(m, k).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    private fun bool(m: Map<String, Any?>, k: String): Boolean = m[k] as? Boolean ?: bad("'$k' is missing or wrong")

    private fun read(text: String): BackupData {
        val root = map(MiniJson.parse(text), "The backup")
        if (root["format"] != FORMAT) bad("This is not a MIRROR backup")
        val version = long(root, "version")
        if (version < 1 || version > VERSION) bad("This backup comes from a newer version of MIRROR")

        val s = map(root["settings"], "Settings")
        val prefs = PrefsConfig(
            bool(s, "masterEnabled"), bool(s, "quietEnabled"),
            int(s, "quietStartMinute").coerceIn(0, 1439), int(s, "quietEndMinute").coerceIn(0, 1439),
        )

        val collections = list(root["collections"], "Collections").map {
            val c = map(it, "A collection")
            val mode = PickMode.entries.firstOrNull { m -> m.name == c["mode"] } ?: bad("A collection has an unknown mode")
            CollectionConfig(long(c, "id"), str(c, "name").trim().take(Limits.MAX_NAME_LENGTH), mode, int(c, "sortOrder"))
        }
        if (collections.size > Limits.MAX_COLLECTIONS) bad("Too many collections")
        if (collections.map { it.id }.toSet().size != collections.size) bad("Two collections share an id")
        if (collections.any { it.name.isEmpty() }) bad("A collection has no name")
        val ids = collections.map { it.id }.toSet()

        val apps = list(root["apps"], "Apps").map {
            val a = map(it, "An app")
            AppConfig(
                packageName = str(a, "packageName").trim(), label = str(a, "label").trim().take(Limits.MAX_NAME_LENGTH),
                collectionId = long(a, "collectionId"), enabled = bool(a, "enabled"),
                thresholdMinutes = int(a, "thresholdMinutes"), repeatEnabled = bool(a, "repeatEnabled"),
                repeatIntervalMinutes = int(a, "repeatIntervalMinutes"), maxPerVisit = int(a, "maxPerVisit"),
                cooldownMinutes = int(a, "cooldownMinutes"), resetAfterSeconds = int(a, "resetAfterSeconds"),
            ).clamped()
        }
        if (apps.size > Limits.MAX_APPS) bad("Too many apps")
        if (apps.any { it.packageName.isEmpty() }) bad("An app has no package name")
        if (apps.map { it.packageName }.toSet().size != apps.size) bad("An app is listed twice")
        if (apps.any { it.collectionId !in ids }) bad("An app points to a collection that does not exist")

        val messages = list(root["messages"], "Messages").map {
            val m = map(it, "A message")
            MessageConfig(long(m, "id"), long(m, "collectionId"), str(m, "text").trim().take(Limits.MAX_MESSAGE_LENGTH),
                bool(m, "enabled"), long(m, "createdAt"))
        }
        if (messages.size > Limits.MAX_MESSAGES) bad("Too many messages")
        if (messages.map { it.id }.toSet().size != messages.size) bad("Two messages share an id")
        if (messages.any { it.text.isEmpty() }) bad("A message is empty")
        if (messages.any { it.collectionId !in ids }) bad("A message points to a collection that does not exist")

        return BackupData(prefs, collections, apps, messages)
    }
}
