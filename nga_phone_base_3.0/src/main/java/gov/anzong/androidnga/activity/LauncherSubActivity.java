package gov.anzong.androidnga.activity;

import android.app.Fragment;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.annotation.Nullable;

import com.justwen.androidnga.ui.compose.miuix.MiuixFragment;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment;
import sp.phone.ui.fragment.BaseFragment;
import sp.phone.ui.fragment.BoardSubListFragment;

public class LauncherSubActivity extends BaseActivity {

    private BaseFragment mBaseFragment;

    /** Resolved before super.onCreate so the host can pick its Miuix or classic chrome. */
    @Nullable
    private Class<?> mFragmentClass;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setToolbarEnabled(true);
        Intent intent = getIntent();
        String fragmentStr = intent.getStringExtra("fragment");
        mFragmentClass = resolveFragmentClass(fragmentStr);
        super.onCreate(savedInstanceState);
        if (isMiuixPage() && isFullMiuixFragment()) {
            // The fragment draws its whole Miuix page, top app bar included.
            setMiuixContentView(R.id.main_content);
        } else {
            // Classic fragments get the Miuix top app bar above their content in the Miuix
            // appearance, and the toolbar layout in the classic one.
            setClassicOrMiuixContentView(R.layout.activity_toolbar_template, R.id.main_content);
            setupToolbar();
        }
        getOnBackPressedDispatcher().addCallback(this, new FragmentBackCallback(
                () -> mBaseFragment != null && mBaseFragment.isAdded() && mBaseFragment.getView() != null,
                () -> mBaseFragment.onBackPressed(),
                () -> getOnBackPressedDispatcher().onBackPressed()));
        if (fragmentStr != null) {
            commitFragment(fragmentStr);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && mBaseFragment instanceof BoardSubListFragment) {
            // Classic toolbar Up must share the system/Miuix pending-request back owner.
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Nullable
    private static Class<?> resolveFragmentClass(@Nullable String fragmentStr) {
        if (fragmentStr == null) {
            return null;
        }
        try {
            return Class.forName(fragmentStr);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    /** Every hosted page uses Miuix chrome in the Miuix appearance. */
    @Override
    protected boolean isMiuixPage() {
        return isMiuixStyle();
    }

    private boolean isFullMiuixFragment() {
        return mFragmentClass != null && MiuixFragment.class.isAssignableFrom(mFragmentClass);
    }

    private void commitFragment(String fragmentStr) {
        try {
            Object fragment = Class.forName(fragmentStr).newInstance();
            if (fragment instanceof BaseFragment) {
                mBaseFragment = (BaseFragment) fragment;
                Bundle bundle = getIntent().getExtras();
                mBaseFragment.setArguments(bundle);
                getSupportFragmentManager().beginTransaction().replace(R.id.main_content, mBaseFragment).commit();
            } else if (fragment instanceof BasePreferenceFragment) {
                getSupportFragmentManager().beginTransaction().replace(R.id.main_content, (BasePreferenceFragment)fragment).commit();
            } else {
                Bundle bundle = getIntent().getExtras();
                ((Fragment) fragment).setArguments(bundle);
                getFragmentManager().beginTransaction().replace(R.id.main_content, (Fragment) fragment).commit();
            }
        } catch (InstantiationException | IllegalAccessException | ClassNotFoundException e) {
            e.printStackTrace();
        }
    }
}
