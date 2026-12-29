package io.github.mangi.eta.agent.appfunctions

import android.app.appsearch.GenericDocument
import android.util.Base64
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject

/**
 * AppSearch `GenericDocument`（Android 12 / API 31+）与 JSON 的编解码。
 *
 * 单独放在独立对象中：Android 10/11（API 29/30）没有 `android.app.appsearch` 包，
 * 若这些方法留在 AppFunctionNativeBridge 中，加载外层对象时会因方法签名引用缺失类
 * 触发 ART 类验证失败。本对象只由 Api36/Api37（SDK >= 36）调用。
 */
@RequiresApi(31)
internal object AppSearchDocumentCodec {
    private const val MAX_JSON_DEPTH = 10

    fun genericDocumentToJson(doc: GenericDocument, depth: Int = 0): JSONObject {
        val result = JSONObject()
        if (depth >= MAX_JSON_DEPTH) return result
        for (name in doc.propertyNames) {
            val value = doc.getProperty(name) ?: continue
            when (value) {
                is Array<*> -> {
                    val arr = JSONArray()
                    for (item in value) {
                        when (item) {
                            is String -> arr.put(item)
                            is GenericDocument -> arr.put(genericDocumentToJson(item, depth + 1))
                            is ByteArray -> arr.put(Base64.encodeToString(item, Base64.NO_WRAP))
                            null -> Unit
                            else -> arr.put(item.toString())
                        }
                    }
                    result.put(name, arr)
                }
                is LongArray -> result.put(name, JSONArray().apply { value.forEach(::put) })
                is DoubleArray -> result.put(
                    name,
                    JSONArray().apply {
                        value.forEach { d -> if (d.isFinite()) put(d) else put(JSONObject.NULL) }
                    },
                )
                is BooleanArray -> result.put(name, JSONArray().apply { value.forEach(::put) })
                else -> result.put(name, value.toString())
            }
        }
        return result
    }

    fun jsonObjectToGenericDocument(
        json: JSONObject,
        paramTypes: Map<String, AppFunctionDataType>,
        dataTypes: Map<String, AppFunctionDataType>,
        schemaType: String = "",
        depth: Int = 0,
    ): GenericDocument {
        val builder = GenericDocument.Builder<GenericDocument.Builder<*>>("", "", schemaType)
        if (depth >= MAX_JSON_DEPTH) return builder.build()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.isBlank()) throw IllegalArgumentException("参数键名不能为空")
            val value = json.opt(key)
            if (value == null || value === JSONObject.NULL) continue
            val expectedType = paramTypes[key]?.resolve(dataTypes)
            writeProperty(builder, key, value, expectedType, dataTypes, depth)
        }
        return builder.build()
    }

    fun writeProperty(
        builder: GenericDocument.Builder<*>,
        key: String,
        value: Any,
        expectedType: AppFunctionDataType?,
        dataTypes: Map<String, AppFunctionDataType>,
        depth: Int,
    ) {
        when (expectedType?.typeCode) {
            AppFunctionDataType.TYPE_BOOLEAN -> {
                val boolVal = (value as? Boolean) ?: value.toString().toBooleanStrictOrNull()
                    ?: throw IllegalArgumentException("参数 $key 需要布尔值")
                builder.setPropertyBoolean(key, boolVal)
            }
            AppFunctionDataType.TYPE_INT, AppFunctionDataType.TYPE_LONG -> {
                val longVal = when (value) {
                    is Int -> value.toLong()
                    is Long -> value
                    is Number -> value.toLong()
                    else -> value.toString().toLongOrNull()
                } ?: throw IllegalArgumentException("参数 $key 需要整数")
                builder.setPropertyLong(key, longVal)
            }
            AppFunctionDataType.TYPE_FLOAT, AppFunctionDataType.TYPE_DOUBLE -> {
                val doubleVal = (value as? Number)?.toDouble() ?: value.toString().toDoubleOrNull()
                    ?: throw IllegalArgumentException("参数 $key 需要数值")
                if (!doubleVal.isFinite()) throw IllegalArgumentException("参数 $key 数值无效")
                builder.setPropertyDouble(key, doubleVal)
            }
            AppFunctionDataType.TYPE_STRING -> builder.setPropertyString(key, value.toString())
            AppFunctionDataType.TYPE_BYTES -> {
                val bytes = runCatching { Base64.decode(value.toString(), Base64.DEFAULT) }.getOrNull()
                    ?: throw IllegalArgumentException("参数 $key 需要合法 Base64 字符串")
                builder.setPropertyBytes(key, bytes)
            }
            AppFunctionDataType.TYPE_OBJECT, AppFunctionDataType.TYPE_ALL_OF, AppFunctionDataType.TYPE_ONE_OF -> {
                if (value !is JSONObject) throw IllegalArgumentException("参数 $key 需要 JSON 对象")
                val nestedProps = expectedType.flattenedProperties(dataTypes)
                val nestedSchema = expectedType.objectQualifiedName
                builder.setPropertyDocument(
                    key,
                    jsonObjectToGenericDocument(value, nestedProps, dataTypes, nestedSchema, depth + 1),
                )
            }
            AppFunctionDataType.TYPE_ARRAY -> {
                if (value !is JSONArray) throw IllegalArgumentException("参数 $key 需要 JSON 数组")
                writeArrayProperty(builder, key, value, expectedType.itemType?.resolve(dataTypes), dataTypes, depth)
            }
            else -> writeInferredProperty(builder, key, value, dataTypes, depth)
        }
    }

    fun writeArrayProperty(
        builder: GenericDocument.Builder<*>,
        key: String,
        array: JSONArray,
        itemType: AppFunctionDataType?,
        dataTypes: Map<String, AppFunctionDataType>,
        depth: Int,
    ) {
        if (array.length() == 0) {
            when (itemType?.typeCode) {
                AppFunctionDataType.TYPE_BOOLEAN -> builder.setPropertyBoolean(key)
                AppFunctionDataType.TYPE_INT, AppFunctionDataType.TYPE_LONG -> builder.setPropertyLong(key)
                AppFunctionDataType.TYPE_FLOAT, AppFunctionDataType.TYPE_DOUBLE -> builder.setPropertyDouble(key)
                AppFunctionDataType.TYPE_BYTES -> builder.setPropertyBytes(key)
                AppFunctionDataType.TYPE_OBJECT, AppFunctionDataType.TYPE_ALL_OF, AppFunctionDataType.TYPE_ONE_OF ->
                    builder.setPropertyDocument(key)
                else -> builder.setPropertyString(key)
            }
            return
        }
        when (itemType?.typeCode) {
            AppFunctionDataType.TYPE_BOOLEAN -> {
                val items = BooleanArray(array.length()) { i ->
                    (array.opt(i) as? Boolean) ?: throw IllegalArgumentException("参数 $key[$i] 需要布尔值")
                }
                builder.setPropertyBoolean(key, *items)
            }
            AppFunctionDataType.TYPE_INT, AppFunctionDataType.TYPE_LONG -> {
                val items = LongArray(array.length()) { i ->
                    (array.opt(i) as? Number)?.toLong() ?: throw IllegalArgumentException("参数 $key[$i] 需要整数")
                }
                builder.setPropertyLong(key, *items)
            }
            AppFunctionDataType.TYPE_FLOAT, AppFunctionDataType.TYPE_DOUBLE -> {
                val items = DoubleArray(array.length()) { i ->
                    val d = (array.opt(i) as? Number)?.toDouble()
                        ?: throw IllegalArgumentException("参数 $key[$i] 需要数值")
                    if (!d.isFinite()) throw IllegalArgumentException("参数 $key[$i] 数值无效")
                    d
                }
                builder.setPropertyDouble(key, *items)
            }
            AppFunctionDataType.TYPE_BYTES -> {
                val items = Array(array.length()) { i ->
                    runCatching { Base64.decode(array.optString(i), Base64.DEFAULT) }.getOrNull()
                        ?: throw IllegalArgumentException("参数 $key[$i] 需要合法 Base64")
                }
                builder.setPropertyBytes(key, *items)
            }
            AppFunctionDataType.TYPE_OBJECT, AppFunctionDataType.TYPE_ALL_OF, AppFunctionDataType.TYPE_ONE_OF -> {
                val nestedProps = itemType.flattenedProperties(dataTypes)
                val nestedSchema = itemType.objectQualifiedName
                val docs = Array(array.length()) { i ->
                    val obj = array.optJSONObject(i) ?: throw IllegalArgumentException("参数 $key[$i] 需要 JSON 对象")
                    jsonObjectToGenericDocument(obj, nestedProps, dataTypes, nestedSchema, depth + 1)
                }
                builder.setPropertyDocument(key, *docs)
            }
            AppFunctionDataType.TYPE_STRING -> {
                val items = Array(array.length()) { i ->
                    val v = array.opt(i)
                    if (v == null || v === JSONObject.NULL) throw IllegalArgumentException("参数 $key[$i] 不能为 null")
                    v.toString()
                }
                builder.setPropertyString(key, *items)
            }
            else -> writeInferredArray(builder, key, array, dataTypes, depth)
        }
    }

    fun writeInferredProperty(
        builder: GenericDocument.Builder<*>,
        key: String,
        value: Any,
        dataTypes: Map<String, AppFunctionDataType>,
        depth: Int,
    ) {
        when (value) {
            is Boolean -> builder.setPropertyBoolean(key, value)
            is Int -> builder.setPropertyLong(key, value.toLong())
            is Long -> builder.setPropertyLong(key, value)
            is Float -> builder.setPropertyDouble(key, value.toDouble())
            is Double -> builder.setPropertyDouble(key, value)
            is String -> builder.setPropertyString(key, value)
            is JSONObject -> builder.setPropertyDocument(
                key,
                jsonObjectToGenericDocument(value, emptyMap(), dataTypes, "", depth + 1),
            )
            is JSONArray -> writeInferredArray(builder, key, value, dataTypes, depth)
            else -> builder.setPropertyString(key, value.toString())
        }
    }

    fun writeInferredArray(
        builder: GenericDocument.Builder<*>,
        key: String,
        array: JSONArray,
        dataTypes: Map<String, AppFunctionDataType>,
        depth: Int,
    ) {
        if (array.length() == 0) {
            builder.setPropertyString(key)
            return
        }
        val elements = (0 until array.length()).map { array.opt(it) }
        when {
            elements.all { it is Boolean } ->
                builder.setPropertyBoolean(key, *BooleanArray(elements.size) { elements[it] as Boolean })
            elements.all { it is Int || it is Long } ->
                builder.setPropertyLong(key, *LongArray(elements.size) { (elements[it] as Number).toLong() })
            elements.all { it is Number } ->
                builder.setPropertyDouble(key, *DoubleArray(elements.size) { (elements[it] as Number).toDouble() })
            elements.all { it is JSONObject } -> {
                val docs = Array(elements.size) { i ->
                    jsonObjectToGenericDocument(elements[i] as JSONObject, emptyMap(), dataTypes, "", depth + 1)
                }
                builder.setPropertyDocument(key, *docs)
            }
            else -> builder.setPropertyString(key, *Array(elements.size) { elements[it]?.toString().orEmpty() })
        }
    }
}
