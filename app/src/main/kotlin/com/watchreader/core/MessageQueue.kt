package com.watchreader.core

data class QueuedMessage(val text: String, val important: Boolean = false)

/**
 * 提示消息队列：重要报错按顺序完整保留且不被普通提示覆盖；
 * 连续的普通提示仅保留最新一条，避免批量操作时弹窗堆积。
 */
class MessageQueue {
    private var current: QueuedMessage? = null
    private val pending = ArrayDeque<QueuedMessage>()

    fun enqueue(text: String, important: Boolean = false): String? {
        if (text.isBlank()) return current?.text
        val active = current
        if (active == null) {
            current = QueuedMessage(text, important)
            return text
        }
        if (active.text == text || pending.any { it.text == text }) {
            return active.text
        }
        if (important) {
            if (!active.important) {
                pending.addFirst(active)
                current = QueuedMessage(text, true)
            } else {
                pending.addLast(QueuedMessage(text, true))
            }
        } else {
            if (!active.important) {
                current = QueuedMessage(text, false)
            } else {
                pending.removeAll { !it.important }
                pending.addLast(QueuedMessage(text, false))
            }
        }
        return current?.text
    }

    fun dismiss(): String? {
        current = if (pending.isEmpty()) null else pending.removeFirst()
        return current?.text
    }

    fun currentText(): String? = current?.text
}
