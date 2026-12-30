package sp.phone.ui.fragment

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.ArticleCacheActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PermissionUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.topic.TopicCacheImporter
import gov.anzong.androidnga.ui.topic.TopicListUiState
import kotlinx.coroutines.flow.update
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.LegacyArticleCacheArchive
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.util.StringUtils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * @author Justwen
 */
class TopicCacheFragment : TopicSearchFragment() {

    private var hasLoadedOwner = false
    private var visibleOwner: String? = null

    override fun isRefreshEnabled(): Boolean = false

    override fun shouldShowTopBar(): Boolean = true

    override fun initialLoadOnViewCreated(): Boolean = false

    override fun onCreateTitle(): String = "我的缓存"

    override fun onResume() {
        super.onResume()
        val owner = currentCacheOwner()
        if (!hasLoadedOwner || visibleOwner != owner) {
            hasLoadedOwner = true
            visibleOwner = owner
            loadCachePage()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    menuInflater.inflate(R.menu.menu_cache_list, menu)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
                    R.id.menu_cache_export -> {
                        exportCacheTopic()
                        true
                    }
                    R.id.menu_cache_import -> {
                        showFileChooser()
                        true
                    }
                    else -> false
                }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED,
        )
        configFlow.update {
            it.copy(
                refreshEnabled = false,
                removalTitle = getString(R.string.delete_cache_title),
                removalActionText = getString(R.string.delete_cache_action),
                emptyText = getString(R.string.topic_cache_empty),
            )
        }
        ToastUtils.info(getString(R.string.delete_cache_hint))
    }

    override fun onUiStateUpdated(state: TopicListUiState) {
        val emptyText = getString(
            if (state.failedPage > 0) R.string.topic_cache_failed else R.string.topic_cache_empty
        )
        configFlow.update { current ->
            if (current.emptyText == emptyText) current else current.copy(emptyText = emptyText)
        }
    }

    override fun deleteConfirmText(info: ThreadPageInfo): String? {
        val subject = info.subject?.let(StringUtils::unEscapeHtml).orEmpty()
        return getString(R.string.delete_cache_confirm_text, subject)
    }

    override fun onDeleteTopic(info: ThreadPageInfo) {
        if (hasRemovalTarget(info)) {
            viewModel.removeCacheTopic(info, currentCacheOwner())
        }
    }

    override fun onItemClick(info: ThreadPageInfo) {
        val cacheEntry = info.cacheEntry ?: return
        val param = ArticleListParam()
        cacheEntry.applyTo(param)
        val owner = currentCacheOwner()
        if (param.cacheOwner != null && param.cacheOwner != owner) {
            visibleOwner = owner
            hasLoadedOwner = true
            loadCachePage()
            return
        }
        param.loadCache = true
        param.title = StringUtils.unEscapeHtml(info.subject)
        val ctx = context ?: return
        val intent = Intent(ctx, ArticleCacheActivity::class.java).apply {
            putExtras(Bundle().apply {
                putParcelable(ParamKey.KEY_PARAM, param)
            })
        }
        startActivity(intent)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_IMPORT_CACHE && resultCode == Activity.RESULT_OK) {
            if (data == null) return
            importCacheTopic(data.data)
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun currentCacheOwner(): String? = ArticleAccounts.currentOwner()

    private fun loadCachePage() {
        val param = mRequestParam ?: TopicListParam().apply { loadCache = true }
        if (!param.loadCache) return
        viewModel.loadPage(1, param)
    }

    private fun exportCacheTopic() {
        PermissionUtils.requestAsync(this, { granted ->
            if (granted) {
                val dateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault())
                val dateStr = dateFormat.format(Date(System.currentTimeMillis()))
                val destDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).toString() +
                    File.separator + BuildConfig.APPLICATION_ID + File.separator + "cache/cache_$dateStr.zip"
                try {
                    val archive = File(destDir)
                    val parent = archive.parentFile
                    if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                        throw IOException("Cannot create export directory")
                    }
                    val count = FileOutputStream(archive).use { output ->
                        LegacyArticleCacheArchive.exportArchive(ContextUtils.getContext().filesDir, output)
                    }
                    if (count == 0) {
                        archive.delete()
                        ToastUtils.show("没有旧格式缓存可导出；新格式缓存暂不支持导出")
                    } else {
                        ToastUtils.success("旧格式缓存已导出至${destDir}；新格式缓存未包含在内")
                    }
                } catch (_: IOException) {
                    ToastUtils.error("导出失败")
                }
            } else {
                ToastUtils.warn("无存储权限，无法导出！")
            }
        }, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    @Suppress("DEPRECATION")
    private fun showFileChooser() {
        PermissionUtils.request(this, { granted ->
            if (granted) {
                try {
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    startActivityForResult(intent, REQUEST_IMPORT_CACHE)
                } catch (_: ActivityNotFoundException) {
                    ToastUtils.warn("系统不支持导入")
                }
            } else {
                ToastUtils.warn("无存储权限，无法导入！")
            }
        }, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun importCacheTopic(uri: Uri?) {
        val ctx = ContextUtils.getContext()
        if (uri == null || !checkCacheZipFile(ctx, uri)) {
            ToastUtils.error("请选择旧格式缓存 zip 文件")
            return
        }
        TopicCacheImporter.importArchive(
            ctx,
            uri,
            {
                visibleOwner = currentCacheOwner()
                hasLoadedOwner = true
                loadCachePage()
                ToastUtils.success("旧格式缓存导入成功！")
            },
            { ToastUtils.error("导入失败：仅支持旧格式缓存 zip 文件") },
        )
    }

    private fun checkCacheZipFile(context: Context, uri: Uri): Boolean {
        val contentType = context.contentResolver.getType(uri)
        return contentType != null && contentType.contains("zip")
    }
}
