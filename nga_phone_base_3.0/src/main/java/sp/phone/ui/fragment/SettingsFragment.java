package sp.phone.ui.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.AboutActivity;
import gov.anzong.androidnga.activity.BaseActivity;
import gov.anzong.androidnga.activity.LauncherSubActivity;
import gov.anzong.androidnga.activity.SettingsActivity;
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity;
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository;
import gov.anzong.androidnga.update.GithubUpdateDialog;
import gov.anzong.androidnga.util.AppCacheCoordinator;
import gov.anzong.androidnga.util.AutoClearCache;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.base.util.ThreadUtils;
import gov.anzong.androidnga.ui.TabletSplit;
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import gov.anzong.androidnga.common.util.EmoticonOrderStore;
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment;
import gov.anzong.androidnga.ui.miuix.MiuixPreferencesKt;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.fragment.dialog.AlertDialogFragment;
import sp.phone.ui.fragment.dialog.BoardSettingsActions;
import sp.phone.ui.fragment.dialog.ImageDomainDialogFragment;

public class SettingsFragment extends BasePreferenceFragment
        implements Preference.OnPreferenceChangeListener,
        ImageDomainDialogFragment.OnImageDomainSavedListener {

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        addPreferencesFromResource(R.xml.settings);
        mapping(getPreferenceScreen());
        configPreference();
    }

    private void configPreference() {
        findPreference(PreferenceKey.NIGHT_MODE).setEnabled(!ThemeManager.getInstance().isNightModeFollowSystem());
        findPreference(PreferenceKey.MATERIAL_THEME).setEnabled(!ThemeManager.getInstance().isNightMode());
        // 经典外观的配色方案在 Miuix 外观下不起作用。
        findPreference(PreferenceKey.MATERIAL_THEME).setVisible(!ThemeManager.getInstance().isMiuixStyle());
        // 图片域名的选择页带输入框，Miuix 外观下也沿用它，而不是普通下拉。
        findPreference(PreferenceKey.KEY_IMAGE_DOMAIN).getExtras().putBoolean(MiuixPreferencesKt.EXTRA_CUSTOM_DIALOG, true);
        updateTabletOnlyPreferences();
        addMiuixBottomBarStylePreference();

        findPreference(PreferenceKey.KEY_CLEAR_CACHE).setOnPreferenceClickListener(preference -> {
            showClearCacheDialog();
            return true;
        });

        findPreference(PreferenceKey.KEY_RESET_EMOTICON_ORDER).setOnPreferenceClickListener(preference -> {
            showResetEmoticonOrderDialog();
            return true;
        });
        boolean showBoardTools = MiuixChromeKt.isMiuixHost(getActivity());
        String[] boardToolKeys = {
                BoardSettingsActions.ADD_BY_ID,
                BoardSettingsActions.READ_URL,
                BoardSettingsActions.CLEAR_FAVORITES
        };
        for (String key : boardToolKeys) {
            Preference boardTool = findPreference(key);
            if (boardTool != null) {
                boardTool.setVisible(showBoardTools);
                if (showBoardTools) attachBoardSettingsAction(key);
            }
        }

    }

    private void attachBoardSettingsAction(@NonNull String key) {
        Preference preference = findPreference(key);
        if (preference == null) {
            return;
        }
        preference.setOnPreferenceClickListener(clicked -> {
            BoardSettingsActions.show(this, key);
            return true;
        });
    }

    /** Only the bar appearance is configurable; the three destinations are fixed. */
    private void addMiuixBottomBarStylePreference() {
        if (!ThemeManager.getInstance().isMiuixStyle()) {
            return;
        }
        if (findPreference(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE) != null) return;
        ListPreference navigation = new ListPreference(requireContext());
        navigation.setKey(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE);
        navigation.setTitle("底栏样式");
        navigation.setEntries(new CharSequence[]{"常规底栏", "悬浮底栏", "OS4 底栏"});
        navigation.setEntryValues(new CharSequence[]{"classic", "floating", "os4"});
        navigation.setDefaultValue(MiuixHomeNavigationRepository.initialStyle());
        navigation.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        Preference appearance = findPreference(PreferenceKey.KEY_UI_STYLE);
        if (appearance != null && appearance.getParent() != null) {
            androidx.preference.PreferenceGroup group = appearance.getParent();
            int insertionOrder = appearance.getOrder() + 1;
            java.util.List<Preference> snapshot = new java.util.ArrayList<>();
            for (int index = 0; index < group.getPreferenceCount(); index++) snapshot.add(group.getPreference(index));
            // Keep bar style immediately after Appearance; preserve the order of the
            // existing night-mode pair without equal-order title sorting.
            for (Preference item : snapshot) if (item.getOrder() >= insertionOrder && item.getOrder() < Integer.MAX_VALUE) {
                item.setOrder(item.getOrder() + 1);
            }
            navigation.setOrder(insertionOrder);
            group.addPreference(navigation);
        } else {
            getPreferenceScreen().addPreference(navigation);
        }
    }

    /**
     * 只在平板类设备上出现的设置项：「平板分栏」和「首页布局」。手机上没有分栏，也不存在
     * 铺满窗口的布局，隐藏这两项，首页仍走原来的常规宫格代码。
     */
    private void updateTabletOnlyPreferences() {
        boolean tablet = TabletSplit.isTabletDevice(requireContext());
        Preference split = findPreference(PreferenceKey.KEY_TABLET_SPLIT);
        if (split != null) {
            split.setVisible(tablet);
        }
        Preference homeLayout = findPreference(PreferenceKey.KEY_HOME_LAYOUT);
        if (homeLayout != null) {
            homeLayout.setVisible(tablet);
        }
    }

    private void showResetEmoticonOrderDialog() {
        AlertDialogFragment dialogFragment = AlertDialogFragment.create("确认要重置所有表情的自定义顺序吗？");
        dialogFragment.setPositiveClickListener((dialog, which) -> resetEmoticonOrder());
        dialogFragment.show(((BaseActivity) getActivity()).getSupportFragmentManager(), "reset_emoticon_order");
    }

    private void resetEmoticonOrder() {
        EmoticonOrderStore.resetAll();
        ToastUtils.success("表情顺序已重置");
    }

    private void showClearCacheDialog() {
        if (MiuixConfirmationDialogs.show(this, getViewLifecycleOwner(),
                getText(R.string.miuix_clear_cache_title), getText(R.string.miuix_clear_cache_scope),
                getText(R.string.miuix_clear_cache_confirm), getText(android.R.string.cancel),
                (dialog, which) -> clearCache(), null, true)) return;
        AlertDialogFragment dialogFragment = AlertDialogFragment.create("确认要清除缓存吗？");
        dialogFragment.setPositiveClickListener((dialog, which) -> clearCache());
        dialogFragment.show(((BaseActivity)getActivity()).getSupportFragmentManager(),"clear_cache");
    }

    private void clearCache() {
        AutoClearCache.clearManually(ContextUtils.getContext(), result -> {
            if (result == AppCacheCoordinator.Result.CLEARED) {
                ToastUtils.success("缓存清除成功");
            } else if (result == AppCacheCoordinator.Result.BUSY) {
                ToastUtils.info("缓存正在清除，请稍后重试");
            } else {
                ToastUtils.error("缓存未完全清除，请稍后重试");
            }
        });
    }

    /**
     * 「图片域名」用自绘的选择页，而不是 {@code ListPreference} 默认的纯单选对话框——
     * 「自定义」那一项需要在同一页里带上域名输入框，否则输入框只能另占一行设置项。
     */
    @Override
    public void onDisplayPreferenceDialog(@NonNull Preference preference) {
        if (PreferenceKey.KEY_IMAGE_DOMAIN.equals(preference.getKey())) {
            // 用 childFragmentManager，好让对话框能通过 getParentFragment() 找回本 fragment 回调。
            new ImageDomainDialogFragment().show(getChildFragmentManager());
            return;
        }
        super.onDisplayPreferenceDialog(preference);
    }

    /**
     * 选择页直写了 SharedPreferences，此处把 {@code ListPreference} 的内存值拉回一致，
     * 顺带触发 summary 重新回显选中项。
     */
    @Override
    public void onImageDomainSaved() {
        Preference preference = findPreference(PreferenceKey.KEY_IMAGE_DOMAIN);
        if (preference instanceof ListPreference) {
            ((ListPreference) preference).setValue(
                    PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0"));
        }
    }

    @Override
    public void onResume() {
        getActivity().setTitle(R.string.menu_setting);
        super.onResume();
        // 折叠屏开合会改变设备尺寸，回到设置页时重新决定「平板分栏」是否出现。
        updateTabletOnlyPreferences();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {

        if (preference instanceof ListPreference) {
            preference.setSummary(((ListPreference) preference).getEntry());
        }

        String key = preference.getKey();
        switch (key) {
            case PreferenceKey.NIGHT_MODE:
                SettingsActivity.sRecreated = true;
                // The split divider takes the page background; refresh it for the new mode.
                ThreadUtils.postOnMainThreadDelay(() -> TabletSplit.apply(ContextUtils.getContext()), 50);
                break;
            case PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM:
                findPreference(PreferenceKey.NIGHT_MODE).setEnabled(Boolean.FALSE.equals(newValue));
                SettingsActivity.sRecreated = true;
                ThreadUtils.postOnMainThreadDelay(() -> TabletSplit.apply(ContextUtils.getContext()), 50);
                break;
            case PreferenceKey.KEY_TABLET_SPLIT:
                // The value is stored after this returns; apply it once it is.
                ThreadUtils.postOnMainThreadDelay(() -> TabletSplit.apply(ContextUtils.getContext()), 50);
                break;
            case PreferenceKey.KEY_UI_STYLE:
                // Persistence triggers the single animated task-exit owner, not recreation.
                break;
            case PreferenceKey.MATERIAL_THEME:
                SettingsActivity.sRecreated = true;
                ThreadUtils.postOnMainThreadDelay(() -> TabletSplit.apply(ContextUtils.getContext()), 50);
                ThreadUtils.postOnMainThreadDelay(() -> {
                    if (getActivity() != null && !com.justwen.androidnga.ui.compose.miuix.NgaUiStyle.getAppearanceExitInProgress()) {
                        getActivity().recreate();
                    }
                }, 200);
                break;
            default:
                break;

        }
        return true;
    }

    private void setFullScreen(boolean fullScreen) {
        int flag;
        if (fullScreen) {
            getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
            getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (PreferenceKey.KEY_GITHUB_CHECK_UPDATES.equals(preference.getKey())) {
            GithubUpdateDialog.checkManually(requireActivity());
            return true;
        }
        if (PreferenceKey.KEY_ABOUT.equals(preference.getKey())) {
            startActivity(new Intent(requireContext(), AboutActivity.class));
            return true;
        }
        Intent intent;
        if (preference.getFragment() != null && (preference.getFragment().contains("compose") || preference.getKey() != null && preference.getKey().contains("compose"))) {
            intent = new Intent(getActivity(), TemplateComposeActivity.class);
            intent.putExtra("fragment", preference.getFragment());
            startActivity(intent);
            return true;
        } else if (preference.getFragment() != null) {
            intent = new Intent(getActivity(), LauncherSubActivity.class);
            intent.putExtra("fragment", preference.getFragment());
            startActivity(intent);
            return true;
        }
        return super.onPreferenceTreeClick(preference);
    }

}
