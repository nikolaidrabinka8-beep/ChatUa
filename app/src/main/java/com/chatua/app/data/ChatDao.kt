package com.chatua.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats ORDER BY isPinned DESC, lastTimestamp DESC")
    fun observeChats(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE id = :id")
    fun observeChat(id: Long): Flow<ChatEntity?>

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun getChat(id: Long): ChatEntity?

    @Query("SELECT * FROM chats WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getChatByRemoteId(remoteId: String): ChatEntity?

    @Query("SELECT * FROM chats WHERE peerUid = :uid AND kind = 0 LIMIT 1")
    suspend fun getChatByPeer(uid: String): ChatEntity?

    @Query("SELECT * FROM chats")
    suspend fun allChats(): List<ChatEntity>

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND timestamp < :cutoff")
    suspend fun expiredMessages(chatId: Long, cutoff: Long): List<MessageEntity>

    @Insert
    suspend fun insertChat(chat: ChatEntity): Long

    @Update
    suspend fun updateChat(chat: ChatEntity)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChat(id: Long)

    @Query("DELETE FROM chats")
    suspend fun clearChats()

    @Query("UPDATE chats SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE chats SET unread = 0 WHERE id = :id")
    suspend fun clearUnread(id: Long)

    @Query("UPDATE chats SET readAt = :ts WHERE id = :id")
    suspend fun setReadAt(id: Long, ts: Long)

    @Query(
        "UPDATE chats SET unread = (SELECT COUNT(*) FROM messages " +
            "WHERE messages.chatId = chats.id AND messages.isOutgoing = 0 AND messages.timestamp > chats.readAt) " +
            "WHERE id = :id"
    )
    suspend fun recomputeUnread(id: Long)

    @Query("UPDATE chats SET lastMessage = :text, lastTimestamp = :ts, unread = unread + :unreadDelta WHERE id = :id")
    suspend fun updateLast(id: Long, text: String, ts: Long, unreadDelta: Int)

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp ASC, id ASC")
    fun observeMessages(chatId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE mediaType = 0 ORDER BY timestamp DESC LIMIT 5000")
    suspend fun textMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getMessage(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getMessageByRemoteId(remoteId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp DESC, id DESC LIMIT 1")
    suspend fun lastMessage(chatId: Long): MessageEntity?

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM messages WHERE remoteId = :remoteId")
    suspend fun deleteMessageByRemoteId(remoteId: String)

    @Query("UPDATE messages SET isRead = 1 WHERE chatId = :chatId AND isOutgoing = 1")
    suspend fun markOutgoingRead(chatId: Long)

    @Query("UPDATE messages SET isRead = 1 WHERE chatId = :chatId AND isOutgoing = 1 AND timestamp <= :upTo")
    suspend fun markOutgoingReadUpTo(chatId: Long, upTo: Long)
}
