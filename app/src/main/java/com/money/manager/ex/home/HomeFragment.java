/*
 * Copyright (C) 2012-2018 The Android Money Manager Ex Project Team
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.money.manager.ex.home;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.ExpandableListView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.money.manager.ex.Constants;
import com.money.manager.ex.MmexApplication;
import com.money.manager.ex.R;
import com.money.manager.ex.account.AccountEditActivity;
import com.money.manager.ex.account.AccountTypes;
import com.money.manager.ex.common.AmountInputDialog;
import com.money.manager.ex.common.MmxBaseFragmentActivity;
import com.money.manager.ex.common.MmxCursorLoader;
import com.money.manager.ex.common.events.AmountEnteredEvent;
import com.money.manager.ex.core.ContextMenuIds;
import com.money.manager.ex.core.InfoKeys;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.core.UIHelper;
import com.money.manager.ex.core.database.DatabaseManager;
import com.money.manager.ex.currency.CurrencyService;
import com.money.manager.ex.database.QueryAccountBills;
import com.money.manager.ex.database.QueryReportIncomeVsExpenses;
import com.money.manager.ex.database.QueryMobileData;
import com.money.manager.ex.database.SQLDataSet;
import com.money.manager.ex.datalayer.AccountRepository;
import com.money.manager.ex.datalayer.InfoRepositorySql;
import com.money.manager.ex.datalayer.Select;
import com.money.manager.ex.home.events.AccountsTotalLoadedEvent;
import com.money.manager.ex.home.events.RequestAccountFragmentEvent;
import com.money.manager.ex.home.events.RequestPortfolioFragmentEvent;
import com.money.manager.ex.home.events.UsernameLoadedEvent;
import com.money.manager.ex.search.SearchActivity;
import com.money.manager.ex.servicelayer.AccountService;
import com.money.manager.ex.servicelayer.InfoService;
import com.money.manager.ex.settings.AppSettings;
import com.money.manager.ex.settings.LookAndFeelSettings;
import com.money.manager.ex.settings.PreferenceConstants;
import com.money.manager.ex.settings.SettingsActivity;
import com.money.manager.ex.transactions.CheckingTransactionEditActivity;
import com.money.manager.ex.transactions.EditTransactionActivityConstants;
import com.money.manager.ex.transactions.IntentDataParameters;
import com.money.manager.ex.utils.MmxDatabaseUtils;
import com.money.manager.ex.viewmodels.IncomeVsExpenseReportEntity;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;

import java.nio.file.Paths;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;

import javax.inject.Inject;

import dagger.Lazy;
import info.javaperformance.money.Money;
import info.javaperformance.money.MoneyFactory;
import rx.Single;
import rx.SingleSubscriber;
import rx.android.schedulers.AndroidSchedulers;
import rx.schedulers.Schedulers;
import timber.log.Timber;

/**
 * The starting fragment that contains the accounts groups with accounts and their balances.
 */
public class HomeFragment
    extends Fragment
    implements LoaderManager.LoaderCallbacks<Cursor> {

//    private static final long LOADER_USER_NAME = 1;
    private static final int LOADER_ACCOUNT_BILLS = 2;
    private static final int LOADER_INCOME_EXPENSES = 4;
    private static final int LOADER_DASHBOARD_CATEGORIES = 5;
    private static final int LOADER_DASHBOARD_RECENT = 6;
    private String dashboardPeriod = "month";

    private static final String TAG_BALANCE_ACCOUNT = "HomeFragment:BalanceAccount";
    private static final String STATE_HIDE_BALANCES = "HomeFragment:HideBalances";
    private static final int REQUEST_BALANCE_ACCOUNT = 1;

    @Inject Lazy<InfoRepositorySql> infoRepositorySqlLazy;
    @Inject Lazy<RecentDatabasesProvider> mDatabasesLazy;

    private CurrencyService mCurrencyService;
    private boolean mHideReconciled;
    private boolean mHideBalances;
    private boolean mHideBalancesSetManually = false;

    // This is the collapsible list of account groups with accounts.
    private ExpandableListView mExpandableListView;
    private ViewGroup linearHome, linearFooter, linearWelcome;
    private TextView txtTotalAccounts, txtFooterSummary, txtFooterSummaryReconciled;
    private ProgressBar prgAccountBills;
    private FloatingActionButton mFloatingActionButton;
    private ActivityResultLauncher<String[]> profileImagePicker;

    /**
     * List of account types in lowercase (i.e. checking, investment, ...)
     */
    private final List<String> mAccountTypes = new ArrayList<>();
    private final HashMap<String, List<QueryAccountBills>> mAccountsByType = new HashMap<>();
    private final HashMap<String, QueryAccountBills> mTotalsByType = new HashMap<>();

    private Money mGrandTotal = MoneyFactory.fromDouble(0);
    private Money mGrandReconciled = MoneyFactory.fromDouble(0);

    long accountBalancedId = Constants.NOT_SET;
    private QueryAccountBills accountBeingBalanced = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        MmexApplication.getApp().iocComponent.inject(this);

        mCurrencyService = new CurrencyService(getActivity().getApplicationContext());

        refreshSettings();

        profileImagePicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null && getView() != null) {
                try { requireContext().getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException ignored) { }
                ImageView avatar = getView().findViewById(R.id.imageDashboardProfile);
                avatar.setImageURI(uri);
                avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
                requireContext().getSharedPreferences("dashboard_preferences", 0)
                        .edit().putString("profile_image_uri", uri.toString()).apply();
            }
        });

        // The fragment is using a custom option in the actionbar menu.
        // setHasOptionsMenu(true);

        // restore number input binaryDialog reference, if any
        if (savedInstanceState != null) {
            this.accountBalancedId = savedInstanceState.getLong(TAG_BALANCE_ACCOUNT);
            if (savedInstanceState.containsKey(STATE_HIDE_BALANCES)) {
                mHideBalances = savedInstanceState.getBoolean(STATE_HIDE_BALANCES);
                mHideBalancesSetManually = true;
            }
        }
    }

    private void setupMenuProviders() {
        MenuHost menuHost = requireActivity();

        // MenuProvider comune
        menuHost.addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                old_onCreateOptionsMenu(menu, menuInflater);

                MenuItem hideBalancesItem = menu.findItem(R.id.menu_hide_balances);
                if (hideBalancesItem != null) {
                    UIHelper uiHelper = new UIHelper(getActivity());
                    hideBalancesItem.setIcon(uiHelper.getIcon(mHideBalances ?
                            GoogleMaterial.Icon.gmd_visibility : GoogleMaterial.Icon.gmd_visibility_off));
                    hideBalancesItem.setTitle(mHideBalances ? R.string.show_balances : R.string.hide_balances);
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                return old_onOptionsItemSelected(menuItem);
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        // Chiamata al metodo che le classi derivate possono sovrascrivere
        addCustomMenuProviders(menuHost);
    }

    // Metodo hook che le classi derivate possono sovrascrivere
    protected void addCustomMenuProviders(MenuHost menuHost) {
        // Implementazione di default vuota
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        if (container == null) return null;

        // inflate layout
        View view = inflater.inflate(R.layout.home_fragment, container, false);

        linearHome = view.findViewById(R.id.linearLayoutHome);
        txtTotalAccounts = view.findViewById(R.id.textViewTotalAccounts);

        createWelcomeView(view);

        setUpAccountsList(view);

        prgAccountBills = view.findViewById(R.id.progressAccountBills);

        mFloatingActionButton = view.findViewById(R.id.fab);
        // The redesigned dashboard uses its own central Add navigation control.
        // Keep compatibility with layouts that still include the legacy FAB.
        if (mFloatingActionButton != null) {
            mFloatingActionButton.setOnClickListener(v -> startNewTransaction());
        }

        View quickIncome = view.findViewById(R.id.buttonQuickIncome);
        View quickExpense = view.findViewById(R.id.buttonQuickExpense);
        View quickTransfer = view.findViewById(R.id.buttonQuickTransfer);
        if (quickIncome != null) quickIncome.setOnClickListener(v -> startNewTransaction(TransactionTypes.Deposit));
        if (quickExpense != null) quickExpense.setOnClickListener(v -> startNewTransaction(TransactionTypes.Withdrawal));
        if (quickTransfer != null) quickTransfer.setOnClickListener(v -> startNewTransaction(TransactionTypes.Transfer));

        View balanceVisibility = view.findViewById(R.id.buttonBalanceVisibility);
        if (balanceVisibility != null) {
            updateBalanceVisibilityButton(balanceVisibility);
            balanceVisibility.setOnClickListener(v -> {
                mHideBalances = !mHideBalances;
                mHideBalancesSetManually = true;
                updateBalanceVisibilityButton(v);
                startLoaders();
            });
        }

        View searchButton = view.findViewById(R.id.buttonDashboardSearch);
        if (searchButton != null) searchButton.setOnClickListener(v ->
                startActivity(new Intent(getActivity(), SearchActivity.class)));

        View profile = view.findViewById(R.id.imageDashboardProfile);
        String savedProfile = requireContext().getSharedPreferences("dashboard_preferences", 0)
                .getString("profile_image_uri", null);
        if (savedProfile != null) {
            try { ((ImageView) profile).setImageURI(Uri.parse(savedProfile)); }
            catch (Exception ignored) { }
        }
        View editProfile = view.findViewById(R.id.buttonEditProfile);
        if (editProfile != null) editProfile.setOnClickListener(v -> profileImagePicker.launch(new String[]{"image/*"}));

        setupDashboardDateFilters(view);
        refreshBackupStatus(view);
        View backupButton = view.findViewById(R.id.buttonDashboardBackup);
        if (backupButton != null) backupButton.setOnClickListener(v -> createDashboardBackup());

        View settings = view.findViewById(R.id.buttonDashboardSettings);
        if (settings != null) settings.setOnClickListener(v ->
                startActivity(new Intent(getActivity(), SettingsActivity.class)));

        View navTransactions = view.findViewById(R.id.navDashboardTransactions);
        if (navTransactions != null) navTransactions.setOnClickListener(v ->
                startActivity(new Intent(getActivity(), SearchActivity.class)));
        View navAdd = view.findViewById(R.id.navDashboardAdd);
        if (navAdd != null) navAdd.setOnClickListener(v -> startNewTransaction());
        View navMore = view.findViewById(R.id.navDashboardMore);
        if (navMore != null) navMore.setOnClickListener(v ->
                startActivity(new Intent(getActivity(), SettingsActivity.class)));

        return view;
    }

    private void startNewTransaction() {
        startNewTransaction(null);
    }

    private void startNewTransaction(@Nullable TransactionTypes type) {
        Intent intent = new Intent(getActivity(), CheckingTransactionEditActivity.class);
        intent.putExtra(EditTransactionActivityConstants.KEY_TRANS_SOURCE, "HomeFragment.java");
        intent.setAction(Intent.ACTION_INSERT);
        if (type != null) {
            IntentDataParameters params = new IntentDataParameters();
            params.transactionType = type;
            params.amount = MoneyFactory.fromString("0");
            intent.setData(params.toUri());
        }
        startActivity(intent);
    }

    private void updateBalanceVisibilityButton(View button) {
        if (button instanceof Button) {
            ((Button) button).setText(mHideBalances ? "◉ দেখান" : "◎ লুকান");
        }
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupMenuProviders();

        mExpandableListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            private boolean isFabVisible = true;

            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (firstVisibleItem > 0 && isFabVisible) {
                    hideFab();
                    isFabVisible = false;
                } else if (firstVisibleItem == 0 && !isFabVisible) {
                    showFab();
                    isFabVisible = true;
                }
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        EventBus.getDefault().register(this);
    }

    @Override
    public void onStop() {
        EventBus.getDefault().unregister(this);

        super.onStop();
    }

    // Loader event handlers

    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        MmxCursorLoader result;
        Select query;

        switch (id) {
            case LOADER_ACCOUNT_BILLS:
                setListViewAccountBillsVisible(false);

                LookAndFeelSettings settings = new AppSettings(getContext()).getLookAndFeelSettings();
                // compose whereClause
                String where = "";
                // check if show only open accounts
                if (settings.getViewOpenAccounts()) {
                    where = "LOWER(" + QueryAccountBills.STATUS + ")='open'";
                }
                // check if show fav accounts
                if (settings.getViewFavouriteAccounts()) {
                    where = "LOWER(" + QueryAccountBills.FAVORITEACCT + ")='true'";
                }

                QueryAccountBills queryAccountBills = new QueryAccountBills(getActivity());
                query = new Select(queryAccountBills.getAllColumns())
                    .where(where)
                    .orderBy(QueryAccountBills.ACCOUNTTYPE + ", upper(" + QueryAccountBills.ACCOUNTNAME + ")");

                result = new MmxCursorLoader(getActivity(), queryAccountBills.getUri(), query);
                break;

            case LOADER_INCOME_EXPENSES:
                QueryMobileData summaryData = new QueryMobileData(getActivity());
                String summarySql = "SELECT COALESCE(SUM(CASE WHEN TransactionType='Deposit' THEN AmountBaseConvRate ELSE 0 END),0) AS Income, " +
                        "COALESCE(SUM(CASE WHEN TransactionType='Withdrawal' THEN AmountBaseConvRate ELSE 0 END),0) AS Expenses FROM " +
                        summaryData.getSource() + " WHERE Status<>'V' AND " + dashboardDateWhere();
                result = new MmxCursorLoader(getActivity(), new SQLDataSet().getUri(), new Select().where(summarySql));
                break;
            case LOADER_DASHBOARD_CATEGORIES:
                QueryMobileData categoryData = new QueryMobileData(getActivity());
                String categorySql = "SELECT COALESCE(NULLIF(Category,''),'অন্যান্য') AS Category, SUM(ABS(AmountBaseConvRate)) AS TOTAL FROM " +
                        categoryData.getSource() + " WHERE Status<>'V' AND TransactionType='Withdrawal' AND " +
                        dashboardDateWhere() + " GROUP BY Category ORDER BY TOTAL DESC LIMIT 6";
                result = new MmxCursorLoader(getActivity(), new SQLDataSet().getUri(), new Select().where(categorySql));
                break;
            case LOADER_DASHBOARD_RECENT:
                QueryMobileData recentData = new QueryMobileData(getActivity());
                String recentSql = "SELECT ID AS _id, Date, Category, PayeeName, AccountName, AmountBaseConvRate, TransactionType, Notes FROM " +
                        recentData.getSource() + " WHERE Status<>'V' AND " + dashboardDateWhere() +
                        " ORDER BY date(Date) DESC, ID DESC LIMIT 6";
                result = new MmxCursorLoader(getActivity(), new SQLDataSet().getUri(), new Select().where(recentSql));
                break;

            default:
                result = null;
        }
        return  result;
    }

    @Override
    public void onLoaderReset(Loader<Cursor> loader) {
        if (loader.getId() == LOADER_ACCOUNT_BILLS) {
            txtTotalAccounts.setText(mHideBalances ? "****" : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromString("0")));
            setListViewAccountBillsVisible(false);
            mAccountsByType.clear();
            mTotalsByType.clear();
            mAccountTypes.clear();
        }
    }

    @Override
    public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        switch (loader.getId()) {
            case LOADER_ACCOUNT_BILLS:
                try {
                    renderAccountsList(data);
                } catch (Exception e) {
                    Timber.e(e, "rendering account list");
                }

                // set total for accounts in the main Drawer.
                EventBus.getDefault().post(new AccountsTotalLoadedEvent(txtTotalAccounts.getText().toString()));
                break;

            case LOADER_INCOME_EXPENSES:
                double income = 0, expenses = 0;
                if (data != null) {
                    while (data.moveToNext()) {
                        expenses = data.getDouble(data.getColumnIndexOrThrow(IncomeVsExpenseReportEntity.Expenses));
                        income = data.getDouble(data.getColumnIndexOrThrow(IncomeVsExpenseReportEntity.Income));
                    }
                }
                TextView txtIncome = getActivity().findViewById(R.id.textViewIncome);
                TextView txtExpenses = getActivity().findViewById(R.id.textViewExpenses);
                TextView txtDifference = getActivity().findViewById(R.id.textViewDifference);
                // set value
                if (txtIncome != null)
                    txtIncome.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(income)));
                if (txtExpenses != null)
                    txtExpenses.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(Math.abs(expenses))));
                if (txtDifference != null)
                    txtDifference.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(mCurrencyService.getBaseCurrencyId(),
                            MoneyFactory.fromDouble(income - Math.abs(expenses))));
                // manage progressbar
                final ProgressBar barIncome = getActivity().findViewById(R.id.progressBarIncome);
                final ProgressBar barExpenses = getActivity().findViewById(R.id.progressBarExpenses);

                if (barIncome != null && barExpenses != null) {
                    barIncome.setMax((int) (Math.abs(income) + Math.abs(expenses)));
                    barExpenses.setMax((int) (Math.abs(income) + Math.abs(expenses)));

                    long longDuration = getResources().getInteger(android.R.integer.config_longAnimTime);
                    ObjectAnimator animationIncome = ObjectAnimator.ofInt(barIncome, "progress", (int) Math.abs(income));
                    animationIncome.setDuration(longDuration);
                    animationIncome.setInterpolator(new DecelerateInterpolator());
                    animationIncome.start();

                    ObjectAnimator animationExpenses = ObjectAnimator.ofInt(barExpenses, "progress", (int) Math.abs(expenses));
                    animationExpenses.setDuration(longDuration);
                    animationExpenses.setInterpolator(new DecelerateInterpolator());
                    animationExpenses.start();
                }
                break;
            case LOADER_DASHBOARD_CATEGORIES:
                renderDashboardCategories(data);
                break;
            case LOADER_DASHBOARD_RECENT:
                renderDashboardRecent(data);
                break;
        }

        // Close the cursor.
        MmxDatabaseUtils.closeCursor(data);
    }

    // Menu

    public void old_onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.home_menu, menu);
    }

    public boolean old_onOptionsItemSelected(MenuItem item) {
        boolean result = false;

        if (item.getItemId() == R.id.menu_search) {
            startActivity(new Intent(getActivity(), SearchActivity.class));
            return true;
        } else if (item.getItemId() == R.id.menu_hide_balances) {
            mHideBalances = !mHideBalances;
            mHideBalancesSetManually = true;

            UIHelper uiHelper = new UIHelper(getActivity());
            item.setIcon(uiHelper.getIcon(mHideBalances ?
                    GoogleMaterial.Icon.gmd_visibility : GoogleMaterial.Icon.gmd_visibility_off));
            item.setTitle(mHideBalances ? R.string.show_balances : R.string.hide_balances);

            // Refresh the loaders to update the UI
            startLoaders();
            return true;
        }

            return false;
    }

    // End menu.

    @Override
    public void onPause() {
        FragmentActivity parent = getActivity();
        if (parent instanceof AppCompatActivity) {
            AppCompatActivity activity = (AppCompatActivity) parent;
            if (activity.getSupportActionBar() != null) activity.getSupportActionBar().show();
        }
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();

        refreshSettings();

        // The redesigned dashboard owns its complete header; hide the legacy green app bar.
        FragmentActivity parent = getActivity();
        if (parent instanceof AppCompatActivity) {
            AppCompatActivity activity = (AppCompatActivity) getActivity();
            if (activity.getSupportActionBar() != null) activity.getSupportActionBar().hide();

            String dbPath = new AppSettings(activity).getDatabaseSettings().getDatabasePath();
            if (dbPath != null && !dbPath.isEmpty()) {
                DatabaseMetadata metadata = mDatabasesLazy.get().get(dbPath);
                if (metadata != null && metadata.isRemoteSyncServer() && !TextUtils.isEmpty(metadata.remotePath)) {
                    String type = metadata.getRemoteServerType(); // "pocketbase"
                    // String url  = metadata.getRemoteURL();         // "server" or "server:8090"
                    // activity.getSupportActionBar().setSubtitle(type + " @ " + url);
                    activity.getSupportActionBar().setSubtitle(type + ":" + Paths.get(dbPath).getFileName().toString());
                } else {
                    activity.getSupportActionBar().setSubtitle(Paths.get(dbPath).getFileName().toString());
                }
            } else {
                activity.getSupportActionBar().setSubtitle(R.string.path_database_not_exists);
            }
        }

        // reload data.
        startLoaders();
    }


    private String dashboardDateWhere() {
        switch (dashboardPeriod) {
            case "day": return "date(Date)=date('now','localtime')";
            case "week": return "date(Date)>=date('now','localtime','-6 days') AND date(Date)<=date('now','localtime')";
            case "year": return "date(Date)>=date('now','localtime','start of year') AND date(Date)<=date('now','localtime')";
            default: return "date(Date)>=date('now','localtime','start of month') AND date(Date)<=date('now','localtime')";
        }
    }

    private void setupDashboardDateFilters(View root) {
        dashboardPeriod = requireContext().getSharedPreferences("dashboard_preferences", 0)
                .getString("dashboard_period", "month");
        bindPeriodButton(root, R.id.filterDashboardDay, "day");
        bindPeriodButton(root, R.id.filterDashboardWeek, "week");
        bindPeriodButton(root, R.id.filterDashboardMonth, "month");
        bindPeriodButton(root, R.id.filterDashboardYear, "year");
        Button periodButton = root.findViewById(R.id.filterDashboardMonth);
        if (periodButton != null) {
            String label = "month".equals(dashboardPeriod) ? "এই মাস" :
                    "day".equals(dashboardPeriod) ? "আজ" :
                    "week".equals(dashboardPeriod) ? "এই সপ্তাহ" : "এই বছর";
            periodButton.setText(label + " ▾");
        }
        updatePeriodButtonStyles(root);
    }

    private void bindPeriodButton(View root, int id, String period) {
        View button = root.findViewById(id);
        if (button == null) return;
        if (id == R.id.filterDashboardMonth) {
            button.setOnClickListener(v -> {
                android.widget.PopupMenu menu = new android.widget.PopupMenu(requireContext(), button);
                menu.getMenu().add(0, 1, 0, "আজ");
                menu.getMenu().add(0, 2, 1, "এই সপ্তাহ");
                menu.getMenu().add(0, 3, 2, "এই মাস");
                menu.getMenu().add(0, 4, 3, "এই বছর");
                menu.setOnMenuItemClickListener(item -> {
                    String selected = item.getItemId() == 1 ? "day" :
                            item.getItemId() == 2 ? "week" :
                            item.getItemId() == 4 ? "year" : "month";
                    dashboardPeriod = selected;
                    if (button instanceof Button) ((Button) button).setText(item.getTitle() + " ▾");
                    requireContext().getSharedPreferences("dashboard_preferences", 0)
                            .edit().putString("dashboard_period", selected).apply();
                    restartDashboardPeriodLoaders(root);
                    return true;
                });
                menu.show();
            });
        } else {
            button.setOnClickListener(v -> setDashboardPeriod(root, period));
        }
    }

    private void setDashboardPeriod(View root, String period) {
        dashboardPeriod = period;
        requireContext().getSharedPreferences("dashboard_preferences", 0)
                .edit().putString("dashboard_period", period).apply();
        restartDashboardPeriodLoaders(root);
    }

    private void restartDashboardPeriodLoaders(View root) {
        updatePeriodButtonStyles(root);
        LoaderManager manager = getLoaderManager();
        manager.restartLoader(LOADER_INCOME_EXPENSES, null, this);
        manager.restartLoader(LOADER_DASHBOARD_CATEGORIES, null, this);
        manager.restartLoader(LOADER_DASHBOARD_RECENT, null, this);
    }

    private void updatePeriodButtonStyles(View root) {
        int[] ids = {R.id.filterDashboardDay, R.id.filterDashboardWeek,
                R.id.filterDashboardMonth, R.id.filterDashboardYear};
        String[] periods = {"day", "week", "month", "year"};
        for (int i = 0; i < ids.length; i++) {
            Button button = root.findViewById(ids[i]);
            if (button != null) {
                boolean selected = dashboardPeriod.equals(periods[i]);
                button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                        selected ? Color.rgb(36,87,197) : Color.rgb(232,238,249)));
                button.setTextColor(selected ? Color.WHITE : Color.rgb(80,97,127));
            }
        }
    }

    private void renderDashboardCategories(Cursor cursor) {
        if (getView() == null) return;
        android.widget.FrameLayout chartHost = getView().findViewById(R.id.dashboardDonutContainer);
        LinearLayout legend = getView().findViewById(R.id.dashboardCategoryLegend);
        if (chartHost == null || legend == null) return;
        chartHost.removeAllViews();
        legend.removeAllViews();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Float> values = new ArrayList<>();
        ArrayList<Integer> colors = new ArrayList<>();
        int[] palette = {Color.rgb(58,122,226), Color.rgb(80,185,143), Color.rgb(247,174,76),
                Color.rgb(224,104,125), Color.rgb(143,121,211), Color.rgb(73,181,190)};
        if (cursor != null) {
            cursor.moveToPosition(-1);
            while (cursor.moveToNext()) {
                labels.add(cursor.getString(cursor.getColumnIndexOrThrow("Category")));
                values.add((float)Math.max(0, cursor.getDouble(cursor.getColumnIndexOrThrow("TOTAL"))));
                colors.add(palette[(labels.size()-1) % palette.length]);
            }
        }
        if (labels.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("এই সময়ে কোনো খরচ নেই");
            empty.setTextColor(Color.GRAY);
            legend.addView(empty);
            return;
        }
        chartHost.addView(new DashboardDonutView(requireContext(), values, colors));
        for (int i = 0; i < labels.size(); i++) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, 4, 0, 4);
            View dot = new View(requireContext());
            dot.setBackgroundColor(colors.get(i));
            row.addView(dot, new LinearLayout.LayoutParams(10, 10));
            TextView name = new TextView(requireContext());
            name.setText(labels.get(i));
            name.setTextColor(Color.rgb(65,78,101));
            name.setTextSize(12);
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(8, 0, 4, 0);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            TextView amount = new TextView(requireContext());
            amount.setText(mHideBalances ? "****" : mCurrencyService.getCurrencyFormatted(
                    mCurrencyService.getBaseCurrencyId(), MoneyFactory.fromDouble(values.get(i))));
            amount.setTextColor(Color.rgb(85,98,120));
            amount.setTextSize(11);
            row.addView(amount);
            legend.addView(row);
        }
    }

    private void renderDashboardRecent(Cursor cursor) {
        if (getView() == null) return;
        LinearLayout list = getView().findViewById(R.id.dashboardRecentTransactions);
        if (list == null) return;
        list.removeAllViews();
        if (cursor == null || cursor.getCount() == 0) {
            TextView empty = new TextView(requireContext());
            empty.setText("এই সময়ে কোনো লেনদেন নেই");
            empty.setTextColor(Color.GRAY);
            empty.setPadding(6, 12, 6, 12);
            list.addView(empty);
            return;
        }
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            String type = cursor.getString(cursor.getColumnIndexOrThrow("TransactionType"));
            String category = cursor.getString(cursor.getColumnIndexOrThrow("Category"));
            String payee = cursor.getString(cursor.getColumnIndexOrThrow("PayeeName"));
            String account = cursor.getString(cursor.getColumnIndexOrThrow("AccountName"));
            String date = cursor.getString(cursor.getColumnIndexOrThrow("Date"));
            double amount = cursor.getDouble(cursor.getColumnIndexOrThrow("AmountBaseConvRate"));
            boolean income = "Deposit".equals(type);
            LinearLayout row = new LinearLayout(requireContext());
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(4, 10, 4, 10);
            TextView icon = new TextView(requireContext());
            icon.setText(income ? "＋" : "−");
            icon.setTextSize(20);
            icon.setGravity(android.view.Gravity.CENTER);
            icon.setTextColor(income ? Color.rgb(35,140,83) : Color.rgb(190,70,75));
            icon.setBackgroundColor(income ? Color.rgb(225,246,233) : Color.rgb(253,232,232));
            row.addView(icon, new LinearLayout.LayoutParams(38, 38));
            LinearLayout details = new LinearLayout(requireContext());
            details.setOrientation(LinearLayout.VERTICAL);
            details.setPadding(10, 0, 4, 0);
            TextView title = new TextView(requireContext());
            title.setText(!TextUtils.isEmpty(payee) ? payee :
                    (!TextUtils.isEmpty(category) ? category : account));
            title.setTextColor(Color.rgb(35,48,70));
            title.setTextSize(13);
            title.setMaxLines(1);
            details.addView(title);
            TextView subtitle = new TextView(requireContext());
            subtitle.setText((TextUtils.isEmpty(category) ? "অন্যান্য" : category) + "  •  " + date);
            subtitle.setTextColor(Color.rgb(130,140,158));
            subtitle.setTextSize(11);
            details.addView(subtitle);
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            TextView value = new TextView(requireContext());
            value.setText(mHideBalances ? "****" :
                    (income ? "+" : "−") + mCurrencyService.getCurrencyFormatted(
                            mCurrencyService.getBaseCurrencyId(), MoneyFactory.fromDouble(Math.abs(amount))));
            value.setTextColor(income ? Color.rgb(35,140,83) : Color.rgb(190,70,75));
            value.setTextSize(12);
            value.setTypeface(null, android.graphics.Typeface.BOLD);
            row.addView(value);
            list.addView(row);
            View divider = new View(requireContext());
            divider.setBackgroundColor(Color.rgb(239,242,247));
            list.addView(divider, new LinearLayout.LayoutParams(-1, 1));
        }
    }

    private void refreshBackupStatus(View root) {
        if (root == null) return;
        TextView status = root.findViewById(R.id.textDashboardBackupStatus);
        if (status == null) return;
        long time = requireContext().getSharedPreferences("dashboard_preferences", 0)
                .getLong("last_database_backup", 0);
        if (time <= 0) status.setText("☁  এখনো কোনো ম্যানুয়াল ব্যাকআপ তৈরি হয়নি");
        else status.setText("☁  সর্বশেষ ব্যাকআপ: " +
                new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(new Date(time)));
    }

    private void createDashboardBackup() {
        try {
            File source = new File(new DatabaseManager(requireContext()).getDatabasePath());
            if (!source.exists()) throw new java.io.IOException("Database file not found");
            SQLiteDatabase checkpointDb = SQLiteDatabase.openDatabase(source.getAbsolutePath(),
                    null, SQLiteDatabase.OPEN_READWRITE);
            try {
                Cursor checkpoint = checkpointDb.rawQuery("PRAGMA wal_checkpoint(FULL)", null);
                if (checkpoint != null) checkpoint.close();
            } finally {
                checkpointDb.close();
            }
            File base = requireContext().getExternalFilesDir(null);
            if (base == null) base = requireContext().getFilesDir();
            File folder = new File(base, "backups");
            if (!folder.exists() && !folder.mkdirs()) throw new java.io.IOException("Cannot create backup folder");
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            File destination = new File(folder, "MoneyManager_" + stamp + ".mmbak");
            try (FileInputStream input = new FileInputStream(source);
                 FileOutputStream output = new FileOutputStream(destination)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                output.getFD().sync();
            }
            requireContext().getSharedPreferences("dashboard_preferences", 0).edit()
                    .putLong("last_database_backup", System.currentTimeMillis())
                    .putString("last_database_backup_path", destination.getAbsolutePath()).apply();
            refreshBackupStatus(getView());
            new UIHelper(requireContext()).showToast("ব্যাকআপ তৈরি হয়েছে: " + destination.getName());
        } catch (Exception e) {
            Timber.e(e, "Creating dashboard database backup");
            new UIHelper(requireContext()).showToast("ব্যাকআপ তৈরি হয়নি: " + e.getMessage());
        }
    }

    private static class DashboardDonutView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArrayList<Float> values;
        private final ArrayList<Integer> colors;
        DashboardDonutView(android.content.Context context, ArrayList<Float> values, ArrayList<Integer> colors) {
            super(context);
            this.values = values;
            this.colors = colors;
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float total = 0;
            for (Float value : values) total += value;
            if (total <= 0) return;
            float size = Math.min(getWidth(), getHeight()) - 12;
            RectF bounds = new RectF((getWidth()-size)/2, (getHeight()-size)/2,
                    (getWidth()+size)/2, (getHeight()+size)/2);
            float start = -90;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(19);
            paint.setStrokeCap(Paint.Cap.BUTT);
            for (int i = 0; i < values.size(); i++) {
                float sweep = values.get(i) / total * 360f;
                paint.setColor(colors.get(i));
                canvas.drawArc(bounds, start, sweep, false, paint);
                start += sweep;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(45,58,80));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
            canvas.drawText("খরচ", getWidth()/2f, getHeight()/2f+4, paint);
        }
    }

    // Context menu

    /**
     * Context menu for account entries.
     */
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);

        if (!(v instanceof ExpandableListView)) return;

        ExpandableListView.ExpandableListContextMenuInfo info =
                (ExpandableListView.ExpandableListContextMenuInfo) menuInfo;
        int type = ExpandableListView.getPackedPositionType(info.packedPosition);
        int groupPosition = ExpandableListView.getPackedPositionGroup(info.packedPosition);
        int childPosition = ExpandableListView.getPackedPositionChild(info.packedPosition);

        // ignore long-press on group items.
        if (type != ExpandableListView.PACKED_POSITION_TYPE_CHILD) return;

        // get adapter.
        HomeAccountsExpandableAdapter accountsAdapter = (HomeAccountsExpandableAdapter) mExpandableListView.getExpandableListAdapter();
        Object childItem = accountsAdapter.getChild(groupPosition, childPosition);
        QueryAccountBills account = (QueryAccountBills) childItem;

//        menu.setHeaderIcon(android.R.drawable.ic_menu_manage);
        menu.setHeaderTitle(account.getAccountName());
        String[] menuItems = getResources().getStringArray(R.array.context_menu_account_dashboard);
        for(String menuItem : menuItems) {
            menu.add(menuItem);
        }

        // balance account should work only for transaction accounts.
        AccountService service = new AccountService(getActivity());
        List<String> accountTypes = service.getTransactionAccountTypeNames();
        String accountType = account.getAccountType();
        if (accountTypes.contains(accountType)) {
            menu.add(R.string.balance_account);
        }

        // Investment menu items.
        if (accountType.equals(AccountTypes.INVESTMENT.toString())) {
            menu.add(Menu.NONE, ContextMenuIds.Portfolio.getId(), 0, getString(R.string.portfolio));
            menu.add(Menu.NONE, ContextMenuIds.CASH_LEDGER.getId(), 0, getString(R.string.cash_ledger));
        }
    }

    @Override
    public boolean onContextItemSelected(android.view.MenuItem item) {
        boolean result = false;

        // get account id
        QueryAccountBills account = getSelectedAccount(item);
        if (account == null) return false;

        long accountId = account.getAccountId();

        // get the action
        String menuItemTitle = item.getTitle().toString();
        
        if (menuItemTitle.equalsIgnoreCase(getString(R.string.edit))) {
            Intent intent = new Intent(getActivity(), AccountEditActivity.class);
            intent.putExtra(AccountEditActivity.KEY_ACCOUNT_ID, accountId);
            intent.setAction(Intent.ACTION_EDIT);
            startActivity(intent);

            result = true;
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.balance_account))) {
            startBalanceAccount(account);
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.portfolio))) {
            EventBus.getDefault().post(new RequestPortfolioFragmentEvent(accountId));
        }
        else if (menuItemTitle.equalsIgnoreCase(getString(R.string.cash_ledger))) {
            EventBus.getDefault().post(new RequestAccountFragmentEvent(accountId));
        }

        return result;
    }

    // Other

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putLong(TAG_BALANCE_ACCOUNT, this.accountBalancedId);
        outState.putBoolean(STATE_HIDE_BALANCES, mHideBalances);
    }

    // Events

    @Subscribe
    public void onEvent(AmountEnteredEvent event) {
        QueryAccountBills account = this.getAccountBeingBalanced();
        Money currentBalance = MoneyFactory.fromDouble(account.getTotal());

        // calculate the diff.
        Money newBalance = event.amount;
        if (newBalance.compareTo(currentBalance) == 0) return;

        Money difference;
        TransactionTypes transactionType;

        if (newBalance.compareTo(currentBalance) > 0) {
            // new balance > current balance
            difference = newBalance.subtract(currentBalance);
            transactionType = TransactionTypes.Deposit;
        } else {
            // new balance < current balance
            difference = currentBalance.subtract(newBalance);
            transactionType = TransactionTypes.Withdrawal;
        }

        // open a new transaction screen to create a transaction to balance to the entered amount.
        Intent intent = new Intent(getContext(), CheckingTransactionEditActivity.class);
        intent.setAction(Intent.ACTION_INSERT);
        intent.putExtra(EditTransactionActivityConstants.KEY_TRANS_SOURCE, "HomeFragment.java");

        // add balance and transaction type and payee
        IntentDataParameters params = new IntentDataParameters();
        params.accountName = account.getAccountName();
        params.transactionType = transactionType;
        params.payeeName = getContext().getString(R.string.balance_adjustment);
        params.amount = difference;
        params.categoryName = getContext().getString(R.string.cash);
        intent.setData(params.toUri());

        getContext().startActivity(intent);
    }

    // Public

    public void startLoaders() {
        if (!isAdded() || isStateSaved()) {
            return;
        }

        LoaderManager loaderManager = getLoaderManager();
//        loaderManager.restartLoader(LOADER_USER_NAME, null, this);
        loadUsername();
        loaderManager.restartLoader(LOADER_ACCOUNT_BILLS, null, this);
        loaderManager.restartLoader(LOADER_INCOME_EXPENSES, null, this);
        loaderManager.restartLoader(LOADER_DASHBOARD_CATEGORIES, null, this);
        loaderManager.restartLoader(LOADER_DASHBOARD_RECENT, null, this);
    }

    public void startBalanceAccount(QueryAccountBills account) {
        setAccountBeingBalanced(account);

        // get the amount via input binaryDialog.
        long currencyId = account.getCurrencyId();

        AmountInputDialog dialog = AmountInputDialog.getInstance(REQUEST_BALANCE_ACCOUNT,
                MoneyFactory.fromString("0"), currencyId, true);
        dialog.setTargetFragment(this, REQUEST_BALANCE_ACCOUNT);
        dialog.show(getActivity().getSupportFragmentManager(), TAG_BALANCE_ACCOUNT);

        // the task continues in onFinishedInputAmountDialog
    }

    // Private custom methods.

    private void addFooterToExpandableListView(double curTotal, double curReconciled) {
        // manage footer list view
        if (linearFooter == null) {
            linearFooter = (LinearLayout) getActivity().getLayoutInflater().inflate(R.layout.item_account_bills, null);
            // text view into layout
            txtFooterSummary = linearFooter.findViewById(R.id.textViewItemAccountTotal);
            txtFooterSummaryReconciled = linearFooter.findViewById(R.id.textViewItemAccountTotalReconciled);
            if(mHideReconciled) {
                txtFooterSummaryReconciled.setVisibility(View.GONE);
            }
            // set text
            TextView txtTextSummary = linearFooter.findViewById(R.id.textViewItemAccountName);
            txtTextSummary.setText(R.string.summary);
            // invisible image
            ImageView imgSummary = linearFooter.findViewById(R.id.imageViewAccountType);
            imgSummary.setVisibility(View.INVISIBLE);
            // set color textview
            txtTextSummary.setTextColor(Color.GRAY);
            txtFooterSummary.setTextColor(Color.GRAY);
            if(!mHideReconciled) {
                txtFooterSummaryReconciled.setTextColor(Color.GRAY);
            }
        }
        // remove footer
        mExpandableListView.removeFooterView(linearFooter);
        // set text
        txtTotalAccounts.setText(mHideBalances ? "****" : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromDouble(curTotal)));
        txtFooterSummary.setText(txtTotalAccounts.getText());
        if(!mHideReconciled) {
            txtFooterSummaryReconciled.setText(mHideBalances ? "****" : mCurrencyService.getBaseCurrencyFormatted(MoneyFactory.fromDouble(curReconciled)));
        }
        // add footer
        mExpandableListView.addFooterView(linearFooter, null, false);
    }

    private void createWelcomeView(View view) {
        linearWelcome = view.findViewById(R.id.linearLayoutWelcome);

        // basic preferences
        Button buttonSettings = view.findViewById(R.id.buttonSettings);
        if (buttonSettings != null) {
            buttonSettings.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(getActivity(), SettingsActivity.class));
                }
            });
        }

        // Show current database
        TextView currentDatabaseTextView = view.findViewById(R.id.currentDatabaseTextView);
        if (currentDatabaseTextView != null) {
            String path = new DatabaseManager(getContext()).getDatabasePath();
            currentDatabaseTextView.setText(path);
        }

        // add account button
        Button btnAddAccount = view.findViewById(R.id.buttonAddAccount);
        if (btnAddAccount != null) {
            btnAddAccount.setOnClickListener(new OnClickListener() {

                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(getActivity(), AccountEditActivity.class);
                    intent.setAction(Intent.ACTION_INSERT);
                    startActivity(intent);
                }
            });
        }
    }

    private QueryAccountBills getAccountBeingBalanced() {
        if (this.accountBeingBalanced == null) {
            AccountRepository repository = new AccountRepository(getContext());
            this.accountBeingBalanced = repository.loadAccountBills(this.accountBalancedId);
        }
        return this.accountBeingBalanced;
    }

    /**
     * Load username on the background thread, set the username and then fire an event.
     * This should be moved to the MainActivity, which actually handles the event and updates the UI.
     */
    private void loadUsername() {
        ((MmxBaseFragmentActivity) getActivity()).compositeSubscription.add(
        Single.fromCallable(new Callable<String>() {
            @Override
            public String call() throws Exception {
                InfoService infoService = new InfoService(getActivity());
                return infoService.getInfoValue(InfoKeys.USERNAME);
            }
        })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(new SingleSubscriber<String>() {
                @Override
                public void onSuccess(String value) {
                    MmexApplication.getApp().setUserName(value);
                    EventBus.getDefault().post(new UsernameLoadedEvent());
                }

                @Override
                public void onError(Throwable error) {
                    Timber.e(error, "error loading username");
                }
            })
        );
    }

    private void setAccountBeingBalanced(QueryAccountBills account) {
        this.accountBeingBalanced = account;
        accountBalancedId = account.getAccountId();
    }

    /**
     * @param visible if visible set true show the listview; false show progressbar
     */
    private void setListViewAccountBillsVisible(boolean visible) {
        if (visible) {
            mExpandableListView.setVisibility(View.VISIBLE);
            prgAccountBills.setVisibility(View.GONE);
        } else {
            mExpandableListView.setVisibility(View.GONE);
            prgAccountBills.setVisibility(View.VISIBLE);
        }
    }

    private void setUpAccountsList(View view) {
        mExpandableListView = getExpandableListView(view);

        // Handle clicking on an account.
        mExpandableListView.setOnChildClickListener(new ExpandableListView.OnChildClickListener() {
            @Override
            public boolean onChildClick(ExpandableListView parent, View v, int groupPosition,
                                        int childPosition, long id) {
                QueryAccountBills selectedAccount = mAccountsByType.get(mAccountTypes.get(groupPosition))
                        .get(childPosition);
                if (selectedAccount == null) return false;

                long accountId = selectedAccount.getAccountId();
                String accountType = mAccountTypes.get(groupPosition);

                Object event;

                if (accountType.equalsIgnoreCase(AccountTypes.INVESTMENT.toString())) {
                    event = new RequestPortfolioFragmentEvent(accountId);
                } else {
                    event = new RequestAccountFragmentEvent(accountId);
                }
                EventBus.getDefault().post(event);
                return true;
            }
        });

        // store preferences when groups are collapsed/expanded
        mExpandableListView.setOnGroupCollapseListener(new ExpandableListView.OnGroupCollapseListener() {
            @Override
            public void onGroupCollapse(int groupPosition) {
                // update collapsed group setting
                final boolean groupVisible = false;
                // update each group visibility into its own preferences.
                AppSettings settings = new AppSettings(getActivity());
                String key = getSettingsKeyFromGroupPosition(groupPosition);
                // store value.
                settings.set(key, groupVisible);
            }
        });
        mExpandableListView.setOnGroupExpandListener(new ExpandableListView.OnGroupExpandListener() {
            @Override
            public void onGroupExpand(int groupPosition) {
                // update expanded group setting
                final boolean groupVisible = true;
                // update each group visibility into its own preferences.
                AppSettings settings = new AppSettings(getActivity());
                String key = getSettingsKeyFromGroupPosition(groupPosition);
                // store value.
                settings.set(key, groupVisible);
            }
        });

        registerForContextMenu(mExpandableListView);
    }

    private String getSettingsKeyFromGroupPosition(int groupPosition) {
        // get group name from position
        String accountType = mAccountTypes.get(groupPosition);
        String key = getActivity().getString(PreferenceConstants.PREF_DASHBOARD_GROUP_VISIBLE);
        key += "-" + accountType;

        return key;
    }

    private void setVisibilityOfAccountGroups() {
        // set visibility of the account groups.
        AppSettings settings = new AppSettings(getContext());
        // Expand groups based on their visibility preferences.
        for (int i = 0; i < mAccountTypes.size(); i++) {
            // Check saved visibility preferences. Some groups might be collapsed.
            String key = getSettingsKeyFromGroupPosition(i);
            boolean expanded = settings.get(key, true);

            if(expanded) {
                mExpandableListView.expandGroup(i);
            }
        }
    }

    private QueryAccountBills getSelectedAccount(android.view.MenuItem item){
        ExpandableListView.ExpandableListContextMenuInfo info = null;
        ContextMenu.ContextMenuInfo menuInfo = item.getMenuInfo();
        // clicking any context item in child fragments will also come here. We need only
        // the context menu items from the Home fragment.
        if (menuInfo instanceof ExpandableListView.ExpandableListContextMenuInfo) {
            info = (ExpandableListView.ExpandableListContextMenuInfo) menuInfo;
        }
        if (info == null) return null;

        int groupPos, childPos;
        int type = ExpandableListView.getPackedPositionType(info.packedPosition);
        if (type != ExpandableListView.PACKED_POSITION_TYPE_CHILD) return null;

        // Get the account.

        groupPos = ExpandableListView.getPackedPositionGroup(info.packedPosition);
        childPos = ExpandableListView.getPackedPositionChild(info.packedPosition);

        HomeAccountsExpandableAdapter accountsAdapter = (HomeAccountsExpandableAdapter) mExpandableListView.getExpandableListAdapter();
        QueryAccountBills account = null;
        try {
            account = (QueryAccountBills) accountsAdapter.getChild(groupPos, childPos);
        } catch (Exception e) {
            Timber.e(e, "getting the selected account id");
        }

        return account;
    }

    private void renderAccountsList(Cursor cursor) {
        linearHome.setVisibility(cursor != null && cursor.getCount() > 0 ? View.VISIBLE : View.GONE);
        linearWelcome.setVisibility(linearHome.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);

        mAccountsByType.clear();
        mTotalsByType.clear();
        mAccountTypes.clear();
        mGrandTotal = MoneyFactory.fromDouble(0);
        mGrandReconciled = MoneyFactory.fromDouble(0);

        // display individual accounts with balances
        if (cursor != null) {
            showAccountTotals(cursor);
        }

        // write accounts total
        addFooterToExpandableListView(mGrandTotal.toDouble(), mGrandReconciled.toDouble());

        // create adapter
        HomeAccountsExpandableAdapter expandableAdapter = new HomeAccountsExpandableAdapter(getActivity(),
                mAccountTypes, mAccountsByType, mTotalsByType, mHideReconciled, mHideBalances);
        // set adapter and shown
        mExpandableListView.setAdapter(expandableAdapter);

        setVisibilityOfAccountGroups();
        setListViewAccountBillsVisible(true);
    }

    private void showAccountTotals(Cursor cursor) {
        while (cursor.moveToNext()) {
            QueryAccountBills accountTransaction = new QueryAccountBills(getActivity());
            accountTransaction.setValueFromCursor(cursor);

            if (accountTransaction.getAccountType().equalsIgnoreCase(AccountTypes.SHARES.toString())) {
                continue; // ignore stock account
            }

            double total = accountTransaction.getTotalBaseConvRate();
            double totalReconciled = accountTransaction.getReconciledBaseConvRate();

                mGrandTotal = mGrandTotal.add(MoneyFactory.fromDouble(total));
                mGrandReconciled = mGrandReconciled.add(MoneyFactory.fromDouble(totalReconciled));

            String accountType = accountTransaction.getAccountType().toLowerCase();
            QueryAccountBills totalForType;
            if (!mAccountTypes.contains(accountType)) {
                // add to the list of account types
                mAccountTypes.add(accountType);

                totalForType = new QueryAccountBills(getActivity());
                totalForType.setAccountType(accountType);

                // set group title
                if (AccountTypes.CASH.name().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.cash_accounts));
                } else if (AccountTypes.CHECKING.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.bank_accounts));
                } else if (AccountTypes.TERM.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.term_accounts));
                } else if (AccountTypes.CREDIT_CARD.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.credit_card_accounts));
                } else if (AccountTypes.INVESTMENT.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.investment_accounts));
                } else if (AccountTypes.LOAN.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.loan_account));
                } else if (AccountTypes.SHARES.toString().equalsIgnoreCase(accountType)) {
                    totalForType.setAccountName(getString(R.string.shares_accounts));
                }
                mTotalsByType.put(accountType, totalForType);
            }

            totalForType = mTotalsByType.get(accountType);
            double reconciledBaseConversionRate = totalForType.getReconciledBaseConvRate() +
                    accountTransaction.getReconciledBaseConvRate();
            totalForType.setReconciledBaseConvRate(reconciledBaseConversionRate);
            double totalBaseConversionRate = totalForType.getTotalBaseConvRate() +
                    accountTransaction.getTotalBaseConvRate();
            totalForType.setTotalBaseConvRate(totalBaseConversionRate);

            List<QueryAccountBills> listOfAccountsOfType = mAccountsByType.get(accountType);
            if (listOfAccountsOfType == null) {
                listOfAccountsOfType = new ArrayList<>();
                mAccountsByType.put(accountType, listOfAccountsOfType);
            }
            if (!listOfAccountsOfType.contains(accountTransaction)) {
                listOfAccountsOfType.add(accountTransaction);
            }
        }
    }

    private ExpandableListView getExpandableListView(View view) {
        mExpandableListView = view.findViewById(R.id.listViewAccountBills);
        return mExpandableListView;
    }

    private void refreshSettings() {
        AppSettings settings = new AppSettings(getActivity());
        mHideReconciled = settings.getLookAndFeelSettings().getHideReconciledAmounts();
        
        if (!mHideBalancesSetManually) {
            mHideBalances = settings.getLookAndFeelSettings().getHideBalances();
        }

        if (txtFooterSummaryReconciled != null) {
            txtFooterSummaryReconciled.setVisibility(mHideReconciled ? View.GONE : View.VISIBLE);
        }
    }

    private void hideFab() {
        if (mFloatingActionButton != null) {
            mFloatingActionButton.animate()
                    .translationY(mFloatingActionButton.getHeight() + 100) // 移出屏幕底部
                    .setDuration(300)
                    .start();
        }
    }

    private void showFab() {
        if (mFloatingActionButton != null) {
            mFloatingActionButton.animate()
                    .translationY(0)
                    .setDuration(300)
                    .start();
        }
    }
}
