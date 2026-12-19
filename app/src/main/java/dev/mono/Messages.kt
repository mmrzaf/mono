package dev.mono

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Text that is resolved against the resources when it is shown, so non-UI code can name it. */
class Message private constructor(private val resolve: (Resources) -> String) {
    fun text(resources: Resources) = resolve(resources)

    companion object {
        fun of(@StringRes id: Int, vararg args: Any) = Message { it.getString(id, *args) }

        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any) = Message {
            it.getQuantityString(id, count, *args)
        }
    }
}

/** Something to tell the listener, optionally with one action such as Undo. */
class Notice(val message: Message, val action: Message? = null, val onAction: () -> Unit = {})

/** Where services and repositories post notices for the screen to show. */
class Notices {
    private val events = MutableSharedFlow<Notice>(extraBufferCapacity = 16)

    val flow: SharedFlow<Notice> = events.asSharedFlow()

    fun post(message: Message) {
        events.tryEmit(Notice(message))
    }

    fun post(notice: Notice) {
        events.tryEmit(notice)
    }
}
