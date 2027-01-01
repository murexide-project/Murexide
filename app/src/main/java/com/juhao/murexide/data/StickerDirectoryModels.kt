package com.juhao.murexide.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StickerDirectoryAuthor(
    val name: String = "",
    @SerialName("user_id")
    val userId: String? = null
)

@Serializable
data class StickerDirectoryPack(
    val id: Long = 0L,
    val name: String = "",
    val author: StickerDirectoryAuthor = StickerDirectoryAuthor(),
    @SerialName("sticker_count")
    val stickerCount: Int = 0,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("created_unix")
    val createdUnix: Long = 0L
) {
    fun toStickerPack(previewItems: List<StickerItem> = emptyList()): StickerPack = StickerPack(
        id = id,
        name = name,
        createBy = author.userId.orEmpty(),
        createTime = createdUnix,
        stickerItems = previewItems
    )
}

@Serializable
data class StickerDirectoryPackListResponse(
    val total: Int = 0,
    val data: List<StickerDirectoryPack> = emptyList()
)

@Serializable
data class StickerDirectoryPackDetailResponse(
    val data: StickerDirectoryPack? = null
)

@Serializable
data class StickerDirectoryPreviewItem(
    val id: Long = 0L,
    val name: String = "",
    val url: String = ""
) {
    fun toStickerItem(packId: Long): StickerItem = StickerItem(
        id = id,
        name = name,
        url = url,
        stickerPackId = packId
    )
}

@Serializable
data class StickerDirectoryStickersResponse(
    val total: Int = 0,
    val data: List<StickerDirectoryPreviewItem> = emptyList()
)

@Serializable
data class StickerDirectoryErrorBody(
    val code: String = "",
    val message: String = ""
)

@Serializable
data class StickerDirectoryErrorResponse(
    val error: StickerDirectoryErrorBody? = null
)

data class StickerDirectoryPage(
    val total: Int,
    val items: List<StickerDirectoryPack>
)

enum class StickerDirectorySort(
    val apiValue: String,
    val label: String
) {
    CREATED_DESC("created_desc", "最新创建"),
    ID_DESC("id_desc", "ID 降序"),
    ID_ASC("id_asc", "ID 升序"),
    CREATED_ASC("created_asc", "最早创建")
}

enum class StickerSearchMode(
    val label: String,
    val placeholder: String
) {
    NAME("名称", "搜索表情包名称…"),
    AUTHOR_NAME("作者昵称", "搜索作者昵称…"),
    AUTHOR_ID("作者 ID", "输入作者云湖 ID…"),
    PACK_ID("包 ID", "输入表情包 ID…")
}
