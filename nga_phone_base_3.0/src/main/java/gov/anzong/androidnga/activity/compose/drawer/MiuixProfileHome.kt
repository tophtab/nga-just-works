package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.justwen.androidnga.ui.compose.miuix.MiuixButtonSurface
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import gov.anzong.androidnga.R
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class MiuixProfileLink(val title: String, val icon: Int) {
    Topics("我的主题", R.drawable.ic_drawer_topics),
    Replies("我的回复", R.drawable.ic_drawer_replies),
    Favorites("我的收藏", R.drawable.ic_drawer_favorites),
    Cache("我的缓存", R.drawable.ic_drawer_cache),
    Messages("短消息", R.drawable.ic_drawer_messages),
    Details("资料详情", R.drawable.ic_person),
}

private val posts = listOf(MiuixProfileLink.Topics, MiuixProfileLink.Replies)
private val saved = listOf(MiuixProfileLink.Favorites, MiuixProfileLink.Cache)
private val shortcuts = posts + saved

@Composable
internal fun ProfileHeader(
    state: MiuixMyProfileState,
    showAccountMenu: Boolean,
    visible: Boolean,
    onLogin: () -> Unit,
    onAvatar: (() -> Unit)?,
    showGroup: Boolean,
) {
    val target = state.target
    val owner = state.owner
    val details = state.details
    val title = details?.name ?: if (target != null) {
        target.username ?: target.uid?.let { "UID $it" } ?: "个人资料"
    } else owner?.name ?: "未登录"
    val summary = if (target != null) {
        details?.uid?.let { "UID $it" } ?: "正在读取服务器资料"
    } else owner?.let { "UID ${it.uid}" }.orEmpty()
    val editable = target == null && owner != null
    val avatarContent: @Composable () -> Unit = {
        val fallback = painterResource(if (target == null && owner == null) R.drawable.drawerdefaulticon
            else com.justwen.androidnga.module.message.R.drawable.default_avatar)
        val avatar = remember(details?.avatarUrl, owner?.avatarUrl, target) {
            val raw = if (target != null) details?.avatarUrl else details?.avatarUrl?.takeIf(String::isNotBlank) ?: owner?.avatarUrl
            FunctionUtils.parseAvatarUrl(raw)
        }
        val edit = if (editable) Modifier.clickable(
            enabled = visible && onAvatar != null, role = Role.Button,
        ) { onAvatar?.invoke() } else Modifier
        Box(Modifier.padding(end = 16.dp).size(64.dp).then(edit)) {
            AsyncImage(
                model = avatar, placeholder = fallback, error = fallback, fallback = fallback,
                contentDescription = if (editable) "修改头像" else null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(CircleShape),
            )
            if (editable) Icon(
                NgaSymbolIcons.Edit, contentDescription = null, tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).size(24.dp)
                    .background(MiuixTheme.colorScheme.primary, CircleShape)
                    .border(2.dp, MiuixTheme.colorScheme.surfaceContainer, CircleShape).padding(5.dp),
            )
        }
    }
    val accountMenu: @Composable RowScope.() -> Unit = {
        if (target == null && showAccountMenu) {
            MiuixButtonSurface(onGray = false) { MiuixProfileAccountMenu(onLogin = onLogin, enabled = visible) }
        }
    }
    if (!editable) {
        BasicComponent(title = title, summary = summary, startAction = avatarContent, endActions = accountMenu)
        return
    }
    BasicComponent(startAction = avatarContent, endActions = accountMenu) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MiuixTheme.textStyles.title3, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterVertically))
            if (showGroup && details != null) {
                Text(details.group, style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.align(Alignment.CenterVertically)
                        .background(MiuixTheme.colorScheme.tertiaryContainer, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        Text(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun ProfileStats(details: MiuixMyProfileDetails?) {
    ProfileDivider()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Stat("发帖数", details?.postCount, Modifier.weight(1f))
        Stat("威望", details?.fame, Modifier.weight(1f))
        Stat("金钱", details?.moneyLabel, Modifier.weight(1.5f), compact = true)
    }
}

@Composable
private fun Stat(label: String, value: String?, modifier: Modifier, compact: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value ?: "—", style = if (compact) MiuixTheme.textStyles.body2 else MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun ProfileDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp).background(MiuixTheme.colorScheme.dividerLine))
}

@Composable
internal fun ProfileShortcuts(onLink: (MiuixProfileLink) -> Unit) {
    ProfileDivider()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
        val columns = if (maxWidth >= 272.dp * LocalDensity.current.fontScale) 4 else 2
        Column {
            shortcuts.chunked(columns).forEach { links ->
                Row(Modifier.fillMaxWidth()) {
                    links.forEach { link ->
                        Column(
                            Modifier.weight(1f).heightIn(min = 72.dp).miuixRowClip()
                                .clickable(role = Role.Button) { onLink(link) }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                        ) {
                            ProfileLinkIcon(link)
                            Text(link.title, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileLinkIcon(link: MiuixProfileLink) {
    Icon(painterResource(link.icon), contentDescription = null, modifier = Modifier.size(24.dp),
        tint = MiuixTheme.colorScheme.onSurface)
}

internal fun LazyListScope.profileLinks(grouped: Boolean, onLink: (MiuixProfileLink) -> Unit) {
    if (grouped) {
        profileGroup("资料与消息", listOf(MiuixProfileLink.Details, MiuixProfileLink.Messages), onLink)
        profileGroup("我的帖子", posts, onLink)
        profileGroup("收藏与缓存", saved, onLink)
    } else {
        profileGroup(null, listOf(MiuixProfileLink.Messages), onLink)
    }
}

internal fun LazyListScope.profileGroup(title: String?, links: List<MiuixProfileLink>, onLink: (MiuixProfileLink) -> Unit) {
    item(key = links.first().name) {
        Column {
            if (title != null) SmallTitle(title, insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp))
            Card(Modifier.fillMaxWidth()) {
                links.forEach { link ->
                    ArrowPreference(
                        title = link.title, modifier = Modifier.miuixRowClip(),
                        startAction = { ProfileLinkIcon(link) }, onClick = { onLink(link) },
                    )
                }
            }
        }
    }
}
