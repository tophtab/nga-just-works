package gov.anzong.androidnga.ui.post

import androidx.compose.ui.text.input.TextFieldValue
import sp.phone.param.PostParam

enum class PostEditorPanel {
    None,
    Emoticon,
    Format,
    Category,
    Attachment,
}

data class PostAccountItem(
    val index: Int,
    val userId: String,
    val nickName: String,
    val avatarUrl: String? = null,
)

data class PostAttachmentItem(
    val url: String,
    val localUri: String? = null,
    val attachCode: String = "",
    val checkCode: String = "",
)

data class TopicPostUiState(
    val param: PostParam = PostParam(null, null, null),
    val action: String = "new",
    val title: String = "",
    val body: TextFieldValue = TextFieldValue(""),
    val isAnonymous: Boolean = false,
    val isWysiwyg: Boolean = true,
    val isPrepared: Boolean = false,
    val isPreparing: Boolean = false,
    val isSending: Boolean = false,
    val isUploading: Boolean = false,
    val activePanel: PostEditorPanel = PostEditorPanel.None,
    val accounts: List<PostAccountItem> = emptyList(),
    val selectedAccountIndex: Int = 0,
    val attachments: List<PostAttachmentItem> = emptyList(),
    val showTitleField: Boolean = true,
    val isMiuixStyle: Boolean = false,
    val isFloatingSendButton: Boolean = true,
    val statusMessage: String? = null,
    val categories: List<String> = emptyList(),
    val isLoadingCategories: Boolean = false,
)

sealed interface TopicPostEvent {
    data class PostSucceeded(
        val message: String,
        val replyRefreshTid: Int?,
    ) : TopicPostEvent

    data class ShowMessage(
        val message: String,
        val isError: Boolean = false,
    ) : TopicPostEvent

    data class UploadFailed(
        val message: String,
    ) : TopicPostEvent
}
