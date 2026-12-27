package io.github.jack4b.lekkos

import androidx.annotation.StringRes
import io.github.jack4b.lekkos.core.session.SessionRecord
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** Krótkie komunikaty dla Snackbara. */
sealed interface Message {
    class Text(@param:StringRes val text: Int, vararg val args: Any) : Message

    /** Udana pojedyncza zmiana, z możliwością cofnięcia. */
    data class Changed(val record: SessionRecord) : Message
    data object NeedsShizuku : Message
    data object CrashFound : Message
}

class MessageBus {
    private val channel = Channel<Message>(Channel.BUFFERED)
    val messages: Flow<Message> = channel.receiveAsFlow()

    fun send(message: Message) {
        channel.trySend(message)
    }

    fun send(@StringRes text: Int, vararg args: Any) = send(Message.Text(text, *args))
}
