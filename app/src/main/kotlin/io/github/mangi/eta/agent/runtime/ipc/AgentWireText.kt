package io.github.mangi.eta.agent.runtime.ipc

import io.github.mangi.eta.core.getParcelableCompat
import android.os.Binder
import android.os.Message
import android.os.Messenger
import android.os.Bundle
import android.os.ParcelFileDescriptor
import java.io.File

/** 大文本通过已取消目录链接的只读文件传输；Binder 只携带描述符与长度。 */
internal object AgentWireText {
    private const val INLINE_CHARS = 16_384
    private const val FD_SUFFIX = "_eta_text_fd"
    private const val SIZE_SUFFIX = "_eta_text_bytes"
    // 单次物化的内存保护，超过时拒绝交付，不截断已落盘的历史。
    private const val MAX_TRANSFER_BYTES = 64L * 1024 * 1024
    // 文件通道不可用时退化为内联字符串的上限。Runtime 与入口在同进程，
    // Bundle 不经过 Parcel，内联文本不受 Binder 事务预算限制。
    private const val MAX_INLINE_FALLBACK_CHARS = 512 * 1024

    fun put(bundle: Bundle, key: String, text: String, directory: File?) {
        if (directory == null || text.length <= INLINE_CHARS) {
            bundle.putString(key, text)
            return
        }
        val bytes = if (text.length <= MAX_TRANSFER_BYTES) text.toByteArray(Charsets.UTF_8) else null
        val descriptor = bytes
            ?.takeIf { it.size <= MAX_TRANSFER_BYTES }
            ?.let { payload -> openTransferFile(payload, directory) }
        if (descriptor == null || bytes == null) {
            // 旧系统上缓存目录不可写、空间不足或 unlink 失败时，原实现直接抛异常，
            // 整次终态交付失败。这里退化为内联字符串；超上限则放弃完整 JSON，
            // 由调用方使用紧凑字段并依赖结果库恢复。
            if (text.length <= MAX_INLINE_FALLBACK_CHARS) bundle.putString(key, text)
            return
        }
        bundle.putParcelable(key + FD_SUFFIX, descriptor)
        bundle.putLong(key + SIZE_SUFFIX, bytes.size.toLong())
    }

    private fun openTransferFile(payload: ByteArray, directory: File): ParcelFileDescriptor? = runCatching {
        val file = File.createTempFile("eta-context-", ".json", directory)
        try {
            file.outputStream().use { it.write(payload) }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            // 描述符已打开，目录项可以立刻取消链接；删除失败不影响本次交付。
            runCatching { file.delete() }
        }
    }.getOrNull()

    fun hasDescriptor(bundle: Bundle, key: String): Boolean = bundle.containsKey(key + FD_SUFFIX)

    fun read(bundle: Bundle, key: String): String? {
        val descriptor = runCatching {
            bundle.getParcelableCompat(key + FD_SUFFIX, ParcelFileDescriptor::class.java)
        }.getOrNull() ?: return bundle.getString(key)
        bundle.remove(key + FD_SUFFIX)
        // 长度元数据与实际描述符不一致属于损坏数据，按上游语义拒绝并关闭描述符；
        // 只有平台读取异常才退化为内联文本，避免结果丢失。
        val declaredSize = bundle.getLong(key + SIZE_SUFFIX, -1)
        val actualSize = runCatching { descriptor.statSize }.getOrNull()
        if (declaredSize !in 0..MAX_TRANSFER_BYTES || actualSize != declaredSize) {
            runCatching { descriptor.close() }
            bundle.remove(key + SIZE_SUFFIX)
            throw IllegalArgumentException("Invalid history transfer descriptor")
        }
        val text = runCatching {
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                val size = declaredSize
                val bytes = ByteArray(size.toInt())
                var offset = 0
                while (offset < bytes.size) {
                    val read = input.read(bytes, offset, bytes.size - offset)
                    check(read > 0) { "Incomplete history transfer" }
                    offset += read
                }
                check(input.read() == -1) { "History transfer size mismatch" }
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrNull()
        // 描述符不可读时退回内联文本，绝不因传输层异常让整次结果丢失。
        return text ?: bundle.getString(key)
    }

    /** 同进程 Messenger 不经过 Parcel；必须显式复制接收端的描述符所有权。 */
    fun send(target: Messenger?, message: Message) {
        val original = message.data
        var localCopy: Bundle? = null
        try {
            if (target == null) return
            if (target.binder is Binder) {
                val copy = Bundle(original)
                localCopy = copy
                original.keySet().filter { it.endsWith(FD_SUFFIX) }.forEach { key ->
                    val descriptor = runCatching {
                        original.getParcelableCompat(key, ParcelFileDescriptor::class.java)
                    }.getOrNull()
                    val duplicated = descriptor?.let { runCatching { it.dup() }.getOrNull() }
                    if (duplicated != null) {
                        copy.putParcelable(key, duplicated)
                    } else {
                        // 拿不到副本时移除描述符，接收端会退回内联文本而不是空结果。
                        copy.remove(key)
                        copy.remove(key.removeSuffix(FD_SUFFIX) + SIZE_SUFFIX)
                    }
                }
                message.data = copy
            }
            target.send(message)
            localCopy = null
        } finally {
            localCopy?.let(::close)
            close(original)
        }
    }

    fun close(bundle: Bundle) {
        bundle.keySet().filter { it.endsWith(FD_SUFFIX) }.forEach { key ->
            runCatching {
                bundle.getParcelableCompat(key, ParcelFileDescriptor::class.java)?.close()
            }
            bundle.remove(key)
        }
    }
}
