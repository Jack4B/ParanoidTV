package com.paranoidtv.app.storage

import android.content.SharedPreferences
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Awaryjny, wyłącznie w pamięci RAM magazyn [SharedPreferences] używany wyłącznie wtedy,
 * gdy Android Keystore trwale zawiedzie mimo ponowień. Chroni aplikację przed crashem
 * oraz powstrzymuje automatyczne kasowanie zaszyfrowanego pliku z profilami użytkownika.
 */
internal class InMemorySharedPreferences : SharedPreferences {

    private val lock = Any()
    private val data = LinkedHashMap<String, Any?>()
    private val listeners = CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = synchronized(lock) { LinkedHashMap(data) }

    override fun getString(key: String?, defValue: String?): String? =
        synchronized(lock) { (data[key] as? String) ?: defValue }

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        synchronized(lock) {
            val stored = data[key] as? Set<String>
            stored?.toMutableSet() ?: defValues
        }

    override fun getInt(key: String?, defValue: Int): Int =
        synchronized(lock) { (data[key] as? Int) ?: defValue }

    override fun getLong(key: String?, defValue: Long): Long =
        synchronized(lock) { (data[key] as? Long) ?: defValue }

    override fun getFloat(key: String?, defValue: Float): Float =
        synchronized(lock) { (data[key] as? Float) ?: defValue }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        synchronized(lock) { (data[key] as? Boolean) ?: defValue }

    override fun contains(key: String?): Boolean = synchronized(lock) { data.containsKey(key) }

    override fun edit(): SharedPreferences.Editor = InMemoryEditor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        if (listener != null) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        if (listener != null) listeners.remove(listener)
    }

    private inner class InMemoryEditor : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private val removals = LinkedHashSet<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key == null) return@apply
            if (value == null) remove(key) else {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key == null) return@apply
            if (values == null) remove(key) else {
                removals.remove(key)
                pending[key] = values.toSet()
            }
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) {
                removals.remove(key)
                pending[key] = value
            }
        }

        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) {
                pending.remove(key)
                removals.add(key)
            }
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearAll = true
            pending.clear()
            removals.clear()
        }

        override fun commit(): Boolean {
            val changed = mutableListOf<String>()
            synchronized(lock) {
                if (clearAll) {
                    changed.addAll(data.keys)
                    data.clear()
                }
                for (k in removals) {
                    if (data.remove(k) != null) changed.add(k)
                }
                for ((k, v) in pending) {
                    data[k] = v
                    changed.add(k)
                }
            }
            for (k in changed.distinct()) {
                listeners.forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, k) }
            }
            return true
        }

        override fun apply() {
            commit()
        }
    }
}
