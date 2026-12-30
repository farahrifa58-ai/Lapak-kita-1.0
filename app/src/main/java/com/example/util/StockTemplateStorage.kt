package com.example.util

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class StockTemplateItem(
    val productId: Long,
    val sellerId: Long,
    val productName: String,
    val sellerName: String,
    val unit: String,
    val quantity: Int
)

data class SavedStockTemplate(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val items: List<StockTemplateItem>
) {
    val totalQty: Int get() = items.sumOf { it.quantity }
    val itemCount: Int get() = items.size
}

/**
 * UID-scoped persistent storage for reusable daily stock templates and automatic
 * daily ready-stock snapshots (used as fallback source for "Stok Ready Kemarin").
 */
object StockTemplateStorage {
    private const val PREFS_NAME = "lapakkita_stock_templates"
    private const val KEY_TEMPLATES_PREFIX = "templates_"
    private const val KEY_SNAPSHOTS_PREFIX = "daily_snapshots_"
    private const val MAX_SNAPSHOT_DAYS = 14

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun uidKey(uid: String?): String =
        uid?.trim()?.ifBlank { "default" } ?: "default"

    fun getTemplates(context: Context, uid: String): List<SavedStockTemplate> {
        val raw = prefs(context).getString(KEY_TEMPLATES_PREFIX + uidKey(uid), "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val items = decodeItems(obj.optJSONArray("items"))
                    if (items.isEmpty()) continue
                    add(
                        SavedStockTemplate(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = obj.optString("name", "Template Stok"),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            items = items
                        )
                    )
                }
            }.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    fun saveTemplate(
        context: Context,
        uid: String,
        name: String,
        items: List<StockTemplateItem>
    ): SavedStockTemplate? {
        val validItems = items.filter { it.quantity > 0 }
        if (validItems.isEmpty()) return null
        val cleanName = name.trim().ifBlank { "Template Stok Harian" }
        val entry = SavedStockTemplate(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            createdAtMillis = System.currentTimeMillis(),
            items = validItems
        )
        val existing = getTemplates(context, uid).toMutableList()
        existing.add(0, entry)
        persistTemplates(context, uid, existing.take(30))
        return entry
    }

    fun deleteTemplate(context: Context, uid: String, templateId: String) {
        val remaining = getTemplates(context, uid).filterNot { it.id == templateId }
        persistTemplates(context, uid, remaining)
    }

    private fun persistTemplates(context: Context, uid: String, templates: List<SavedStockTemplate>) {
        val arr = JSONArray()
        for (tpl in templates) {
            arr.put(
                JSONObject().apply {
                    put("id", tpl.id)
                    put("name", tpl.name)
                    put("createdAtMillis", tpl.createdAtMillis)
                    put("items", encodeItems(tpl.items))
                }
            )
        }
        prefs(context).edit()
            .putString(KEY_TEMPLATES_PREFIX + uidKey(uid), arr.toString())
            .apply()
    }

    /**
     * Captures the day's ready stock list so the next day automatically has a template
     * even if the user forgets to save one manually or hasn't run daily closing.
     */
    fun saveDailyAutoSnapshot(
        context: Context,
        uid: String,
        dateKey: String,
        items: List<StockTemplateItem>
    ) {
        val valid = items.filter { it.quantity > 0 }
        if (dateKey.isBlank() || valid.isEmpty()) return
        val key = KEY_SNAPSHOTS_PREFIX + uidKey(uid)
        val root = runCatching {
            val raw = prefs(context).getString(key, "").orEmpty()
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }.getOrDefault(JSONObject())

        root.put(dateKey, encodeItems(valid))

        // Keep only the most recent MAX_SNAPSHOT_DAYS snapshots
        val sortedKeys = buildList {
            val iter = root.keys()
            while (iter.hasNext()) add(iter.next())
        }.sortedDescending()
        for (oldKey in sortedKeys.drop(MAX_SNAPSHOT_DAYS)) {
            root.remove(oldKey)
        }

        prefs(context).edit().putString(key, root.toString()).apply()
    }

    /**
     * Returns the snapshot for [beforeDateKey]'s closest earlier date (preferring yesterday).
     */
    fun getLatestSnapshotBeforeDate(
        context: Context,
        uid: String,
        beforeDateKey: String
    ): Pair<String, List<StockTemplateItem>>? {
        val raw = prefs(context).getString(KEY_SNAPSHOTS_PREFIX + uidKey(uid), "").orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val candidateKeys = buildList {
                val iter = root.keys()
                while (iter.hasNext()) {
                    val k = iter.next()
                    if (k < beforeDateKey) add(k)
                }
            }.sortedDescending()
            val bestKey = candidateKeys.firstOrNull() ?: return@runCatching null
            val items = decodeItems(root.optJSONArray(bestKey))
            if (items.isEmpty()) null else bestKey to items
        }.getOrNull()
    }

    private fun encodeItems(items: List<StockTemplateItem>): JSONArray {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("productId", item.productId)
                    put("sellerId", item.sellerId)
                    put("productName", item.productName)
                    put("sellerName", item.sellerName)
                    put("unit", item.unit)
                    put("quantity", item.quantity)
                }
            )
        }
        return arr
    }

    private fun decodeItems(arr: JSONArray?): List<StockTemplateItem> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val qty = o.optInt("quantity", 0)
                if (qty <= 0) continue
                add(
                    StockTemplateItem(
                        productId = o.optLong("productId", 0L),
                        sellerId = o.optLong("sellerId", 0L),
                        productName = o.optString("productName", "Produk"),
                        sellerName = o.optString("sellerName", "Penyetor"),
                        unit = o.optString("unit", "pcs"),
                        quantity = qty
                    )
                )
            }
        }
    }
}
