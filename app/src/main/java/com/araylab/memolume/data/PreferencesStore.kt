package com.araylab.memolume.data

import android.content.Context
import androidx.core.content.edit

internal enum class QuickCreateAction {
    AUDIO,
    IMAGE,
    ATTACHMENT,
    LINK,
    MARKUP,
    LOCATION,
    ;

    companion object {
        val defaultSelection: List<QuickCreateAction> = listOf(AUDIO, IMAGE, ATTACHMENT, LOCATION)

        fun toggle(current: List<QuickCreateAction>, target: QuickCreateAction): List<QuickCreateAction> {
            val next = current.toMutableSet()
            if (target in next) {
                if (next.size <= 1) return canonicalOrder(next)
                next.remove(target)
            } else {
                next.add(target)
            }
            return canonicalOrder(next)
        }

        fun serialize(actions: List<QuickCreateAction>): String =
            canonicalOrder(actions.toSet()).joinToString(",") { it.name }

        fun deserialize(raw: String?): List<QuickCreateAction> {
            if (raw.isNullOrBlank()) return defaultSelection
            val parsed = raw.split(',')
                .mapNotNull { token -> entries.firstOrNull { it.name == token.trim() } }
                .toSet()
            return if (parsed.isEmpty()) defaultSelection else canonicalOrder(parsed)
        }

        private fun canonicalOrder(set: Set<QuickCreateAction>): List<QuickCreateAction> =
            entries.filter { it in set }
    }
}

internal class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadQuickCreateActions(): List<QuickCreateAction> =
        QuickCreateAction.deserialize(prefs.getString(KEY_QUICK_CREATE_ACTIONS, null))

    fun saveQuickCreateActions(actions: List<QuickCreateAction>) {
        prefs.edit { putString(KEY_QUICK_CREATE_ACTIONS, QuickCreateAction.serialize(actions)) }
    }

    private companion object {
        const val PREFS_NAME = "memolume_preferences"
        const val KEY_QUICK_CREATE_ACTIONS = "quick_create_actions"
    }
}
