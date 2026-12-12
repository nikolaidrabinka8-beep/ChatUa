package com.chatua.app.data

/** Человек в группе или канале. role: 0 — участник, 1 — админ, 2 — владелец. */
data class GroupMember(
    val uid: String,
    val name: String,
    val username: String,
    val role: Int,
    val rights: Int,
)

data class GroupInfo(
    val title: String,
    val description: String,
    val ownerId: String,
    val members: List<GroupMember>,
    val memberPerms: Int,
    val publicName: String = "",
    val inviteCode: String = "",
    /** Заблокированные в группе: uid → имя. */
    val banned: Map<String, String> = emptyMap(),
)

/** Что скрыто за ссылкой-приглашением или публичным именем. */
data class LinkInfo(val key: String, val chatId: String, val title: String, val type: String, val alreadyIn: Boolean = false)

data class FoundUser(val uid: String, val name: String, val username: String)

/** Перевод прав между битовой маской (Room, интерфейс) и map в Firestore (правила читают поля по имени). */
object GroupCodec {
    private val keys = listOf(
        "changeInfo" to Rights.CHANGE_INFO,
        "post" to Rights.POST,
        "delete" to Rights.DELETE,
        "ban" to Rights.BAN,
        "invite" to Rights.INVITE,
        "addAdmins" to Rights.ADD_ADMINS,
        "pin" to Rights.PIN,
        "edit" to Rights.EDIT,
    )

    fun rightsToMap(bits: Int): Map<String, Boolean> = keys.associate { (k, b) -> k to ((bits and b) != 0) }

    fun rightsFromMap(map: Map<*, *>?): Int {
        if (map == null) return 0
        return keys.fold(Rights.ADMIN) { acc, (k, b) -> if (map[k] == true) acc or b else acc }
    }

    fun permsToMap(bits: Int): Map<String, Boolean> = mapOf(
        "send" to ((bits and MemberPerms.SEND) != 0),
        "media" to ((bits and MemberPerms.MEDIA) != 0),
        "addMembers" to ((bits and MemberPerms.ADD) != 0),
    )

    fun permsFromMap(map: Map<*, *>?): Int {
        if (map == null) return MemberPerms.ALL
        var bits = 0
        if (map["send"] != false) bits = bits or MemberPerms.SEND
        if (map["media"] != false) bits = bits or MemberPerms.MEDIA
        if (map["addMembers"] != false) bits = bits or MemberPerms.ADD
        return bits
    }
}
