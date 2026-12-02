package it.niedermann.nextcloud.deck.ui;

import static android.os.Build.VERSION;
import static android.os.Build.VERSION_CODES;
import static com.nextcloud.android.sso.AccountImporter.REQUEST_AUTH_TOKEN_SSO;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteConstraintException;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;

import com.bumptech.glide.Glide;
import com.nextcloud.android.sso.AccountImporter;
import com.nextcloud.android.sso.exceptions.AccountImportCancelledException;
import com.nextcloud.android.sso.exceptions.AndroidGetAccountsPermissionNotGranted;
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException;
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppNotInstalledException;
import com.nextcloud.android.sso.model.SingleSignOnAccount;
import com.nextcloud.android.sso.ui.UiExceptionManager;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import it.niedermann.nextcloud.deck.DeckLog;
import it.niedermann.nextcloud.deck.R;
import it.niedermann.nextcloud.deck.databinding.ActivityImportAccountBinding;
import it.niedermann.nextcloud.deck.exceptions.OfflineException;
import it.niedermann.nextcloud.deck.model.Account;
import it.niedermann.nextcloud.deck.model.full.FullBoard;
import it.niedermann.nextcloud.deck.model.ocs.Capabilities;
import it.niedermann.nextcloud.deck.remote.SyncWorker;
import it.niedermann.nextcloud.deck.remote.api.IResponseCallback;
import it.niedermann.nextcloud.deck.remote.api.ResponseCallback;
import it.niedermann.nextcloud.deck.repository.SyncRepository;
import it.niedermann.nextcloud.deck.ui.exception.ExceptionDialogFragment;
import it.niedermann.nextcloud.deck.ui.exception.ExceptionHandler;
import it.niedermann.nextcloud.deck.util.ExecutorServiceProvider;
import okhttp3.Headers;

public class ImportAccountActivity extends AppCompatActivity {

    public static final String EXTRA_RESTORE_ACCOUNT_ID = "restore_account_id";
    private long restoreAccountId = -1;

    private SharedPreferences sharedPreferences;

    private String prefKeyWifiOnly;
    private boolean originalWifiOnlyValue = false;
    private String urlFragmentUpdateDeck;

    private ImportAccountViewModel importAccountViewModel;
    private ActivityImportAccountBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Thread.currentThread().setUncaughtExceptionHandler(new ExceptionHandler(this));

        importAccountViewModel = new ViewModelProvider(this).get(ImportAccountViewModel.class);
        binding = ActivityImportAccountBinding.inflate(getLayoutInflater());

        setContentView(binding.getRoot());

        restoreAccountId = getIntent().getLongExtra(EXTRA_RESTORE_ACCOUNT_ID, -1);

        if (VERSION.SDK_INT < VERSION_CODES.S) {
            binding.image.setClipToOutline(true);
        }

        resetAvatar();

        prefKeyWifiOnly = getString(R.string.pref_key_wifi_only);
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        urlFragmentUpdateDeck = getString(R.string.url_fragment_update_deck);

        originalWifiOnlyValue = sharedPreferences.getBoolean(prefKeyWifiOnly, false);

        importAccountViewModel.hasAccounts().observeOnce(this, hasAccounts -> binding.welcomeText.setText(hasAccounts
                ? getString(R.string.welcome_text_further_accounts)
                : getString(R.string.welcome_text, getString(R.string.app_name))));

        binding.addButton.setOnClickListener((v) -> {
            binding.progressText.setText("");
            binding.addButton.setEnabled(false);
            binding.updateDeckButton.setVisibility(View.GONE);
            try {
                AccountImporter.pickNewAccount(this);
            } catch (NextcloudFilesAppNotInstalledException e) {
                UiExceptionManager.showDialogForException(this, e);
                DeckLog.warn("=============================================================");
                DeckLog.warn("Nextcloud app is not installed. Cannot choose account");
                DeckLog.logError(e);
                binding.addButton.setEnabled(true);
            } catch (AndroidGetAccountsPermissionNotGranted e) {
                binding.addButton.setEnabled(true);
                AccountImporter.requestAndroidAccountPermissionsAndPickAccount(this);
            }
        });
    }

    @Override
    protected void onResume() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onResume();
    }

    @Override
    public boolean onSupportNavigateUp() {
        super.onSupportNavigateUp();
        setResult(RESULT_CANCELED);
        return true;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_AUTH_TOKEN_SSO && resultCode == RESULT_CANCELED) {
            binding.addButton.setEnabled(true);
        } else {
            disableWifiPref().thenAcceptAsync(v -> {
                try {
                    AccountImporter.onActivityResult(requestCode, resultCode, data, ImportAccountActivity.this, new AccountImporter.IAccountAccessGranted() {
                        @Override
                        public void accountAccessGranted(SingleSignOnAccount account) {
                            DeckLog.info("Account access granted for " + account.userId + " (" + account.url + ")");
                            ExecutorServiceProvider.getLinkedBlockingQueueExecutor().execute(() -> {
                                try {
                                    final Account accountToLogin;
                                    if (restoreAccountId != -1) {
                                        DeckLog.info("Restoring data for account " + restoreAccountId);
                                        accountToLogin = importAccountViewModel.getAccountDirectly(restoreAccountId);
                                        accountToLogin.setName(account.name);
                                        accountToLogin.setUserName(account.userId);
                                        accountToLogin.setUrl(account.url);
                                        importAccountViewModel.updateAccountDirectly(accountToLogin);
                                    } else {
                                        accountToLogin = new Account(account.name, account.userId, account.url);
                                    }

                                    runOnUiThreadIfActivityStarted(() -> {
                                        binding.progressCircular.setVisibility(View.VISIBLE);
                                        binding.progressCircular.setIndeterminate(true);
                                        binding.progressText.setText(R.string.progress_import_indeterminate);
                                        setAvatar(accountToLogin);
                                    });

                                    final IResponseCallback<Account> loginCallback = new IResponseCallback<>() {
                                        @Override
                                        public void onResponse(Account createdAccount, Headers headers) {
                                            DeckLog.info("Login response received for account: " + createdAccount.getId());
                                            try {
                                                final var syncManager = new SyncRepository(ImportAccountActivity.this, createdAccount);

                                                syncManager.refreshCapabilities(new ResponseCallback<>(createdAccount) {
                                                    @Override
                                                    public void onResponse(Capabilities response, Headers headers) {
                                                        DeckLog.info("Capabilities refreshed. Server version: " + response.getDeckVersion().getOriginalVersion());
                                                        if (!response.isMaintenanceEnabled()) {
                                                            if (response.getDeckVersion().isSupported()) {
                                                                if (restoreAccountId != -1) {
                                                                    DeckLog.info("Starting database reset for restore...");
                                                                    importAccountViewModel.resetAccountData(restoreAccountId, () -> {
                                                                        DeckLog.info("Reset callback triggered. Saving account and rebooting.");
                                                                        importAccountViewModel.saveCurrentAccountDirectly(createdAccount);
                                                                        runOnUiThreadIfActivityStarted(() -> {
                                                                            restoreWifiPref();
                                                                            SyncWorker.update(getApplicationContext());
                                                                            Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
                                                                            if (intent != null) {
                                                                                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                                                                startActivity(intent);
                                                                            }
                                                                            Runtime.getRuntime().exit(0);
                                                                        });
                                                                    });
                                                                } else {
                                                                    DeckLog.info("Starting normal sync...");
                                                                    final var callback = new IResponseCallback<>() {
                                                                        @Override
                                                                        public void onResponse(Object response, Headers headers) {
                                                                            var progress$ = syncManager.synchronize(new ResponseCallback<>(account) {
                                                                                @Override
                                                                                public void onResponse(Boolean response, Headers headers) {
                                                                                    DeckLog.info("Sync finished successfully.");
                                                                                    restoreWifiPref();
                                                                                    SyncWorker.update(getApplicationContext());
                                                                                    importAccountViewModel.saveCurrentAccount(account);
                                                                                    setResult(RESULT_OK);
                                                                                    finish();
                                                                                }

                                                                                @Override
                                                                                public void onError(Throwable throwable) {
                                                                                    DeckLog.error("Sync error:", throwable);
                                                                                    super.onError(throwable);
                                                                                    setStatusText(throwable.getMessage());
                                                                                    runOnUiThreadIfActivityStarted(() -> ExceptionDialogFragment.newInstance(throwable, createdAccount).show(getSupportFragmentManager(), ExceptionDialogFragment.class.getSimpleName()));
                                                                                    // Safe: synchronize() reports an error only once, and only when its
                                                                                    // down-sync does not write into this account anymore.
                                                                                    rollbackAccountCreation(createdAccount.getId());
                                                                                }
                                                                            });

                                                                            runOnUiThreadIfActivityStarted(() -> progress$.observe(ImportAccountActivity.this, (progress) -> {
                                                                                DeckLog.log("New progress value", progress.first, progress.second);
                                                                                if (progress.first > 0) {
                                                                                    binding.progressCircular.setIndeterminate(false);
                                                                                }
                                                                                if (progress.first < progress.second) {
                                                                                    binding.progressText.setText(getString(R.string.progress_import, progress.first + 1, progress.second));
                                                                                }
                                                                                binding.progressCircular.setProgress(progress.first);
                                                                                binding.progressCircular.setMax(progress.second);
                                                                            }));
                                                                        }
                                                                    };

                                                                    if (response.getDeckVersion().firstCallHasDifferentResponseStructure()) {
                                                                        syncManager.fetchBoardsFromServer(new ResponseCallback<>(account) {
                                                                            @Override
                                                                            public void onResponse(List<FullBoard> response, Headers headers) {
                                                                                callback.onResponse(createdAccount, headers);
                                                                            }

                                                                            @SuppressLint("MissingSuperCall")
                                                                            @Override
                                                                            public void onError(Throwable throwable) {
                                                                                // We proceed with the import anyway. It's just important that one request has been done.
                                                                                callback.onResponse(createdAccount, headers);
                                                                            }
                                                                        });
                                                                    } else {
                                                                        callback.onResponse(createdAccount, headers);
                                                                    }
                                                                }
                                                            } else {
                                                                DeckLog.error("Deck version outdated: " + response.getDeckVersion().getOriginalVersion());
                                                                setStatusText(getString(R.string.deck_outdated_please_update, response.getDeckVersion().getOriginalVersion()));
                                                                runOnUiThreadIfActivityStarted(() -> {
                                                                    binding.updateDeckButton.setOnClickListener((v) -> startActivity(new Intent(Intent.ACTION_VIEW)
                                                                            .setData(Uri.parse(createdAccount.getUrl() + urlFragmentUpdateDeck))));
                                                                    binding.updateDeckButton.setVisibility(View.VISIBLE);
                                                                });
                                                                rollbackAccountCreation(createdAccount.getId());
                                                            }
                                                        } else {
                                                            DeckLog.warn("Maintenance mode enabled.");
                                                            setStatusText(R.string.maintenance_mode);
                                                            rollbackAccountCreation(createdAccount.getId());
                                                        }
                                                    }

                                                    @Override
                                                    public void onError(Throwable throwable) {
                                                        DeckLog.error("Refresh capabilities error:", throwable);
                                                        super.onError(throwable);
                                                        if (throwable instanceof OfflineException o && OfflineException.Reason.OFFLINE.equals(o.getReason())) {
                                                            setStatusText(R.string.you_have_to_be_connected_to_the_internet_in_order_to_add_an_account);
                                                        } else {
                                                            setStatusText(throwable.getMessage());
                                                            runOnUiThreadIfActivityStarted(() -> ExceptionDialogFragment.newInstance(throwable, createdAccount).show(getSupportFragmentManager(), ExceptionDialogFragment.class.getSimpleName()));
                                                        }
                                                        rollbackAccountCreation(createdAccount.getId());
                                                    }
                                                });
                                            } catch (NextcloudFilesAppAccountNotFoundException e) {
                                                DeckLog.error("Account not found in Files App:", e);
                                                setStatusText(e.getMessage());
                                                runOnUiThreadIfActivityStarted(() -> ExceptionDialogFragment.newInstance(e, createdAccount).show(getSupportFragmentManager(), ExceptionDialogFragment.class.getSimpleName()));
                                                rollbackAccountCreation(createdAccount.getId());
                                            }
                                        }

                                        @Override
                                        public void onError(Throwable error) {
                                            IResponseCallback.super.onError(error);
                                            if (error instanceof SQLiteConstraintException) {
                                                DeckLog.warn("Account already added");
                                                runOnUiThreadIfActivityStarted(() -> setStatusText(getString(R.string.account_already_added, accountToLogin.getName())));
                                            } else {
                                                runOnUiThreadIfActivityStarted(() -> {
                                                    setStatusText(error.getMessage());
                                                    ExceptionDialogFragment.newInstance(error, accountToLogin).show(getSupportFragmentManager(), ExceptionDialogFragment.class.getSimpleName());
                                                });
                                            }
                                            runOnUiThreadIfActivityStarted(() -> binding.addButton.setEnabled(true));
                                            restoreWifiPref();
                                            resetAvatar();
                                        }
                                    };

                                    if (restoreAccountId != -1) {
                                        loginCallback.onResponse(accountToLogin, null);
                                    } else {
                                        importAccountViewModel.createAccount(accountToLogin, loginCallback);
                                    }
                                } catch (Exception e) {
                                    DeckLog.logError(e);
                                }
                            });
                        }
                    });
                } catch (AccountImportCancelledException e) {
                    runOnUiThreadIfActivityStarted(() -> binding.addButton.setEnabled(true));
                    restoreWifiPref();
                    DeckLog.info("Account import has been canceled.");
                }
            }, ContextCompat.getMainExecutor(this));
        }
    }

    @Override
    protected void onStop() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        this.binding = null;
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        AccountImporter.onRequestPermissionsResult(requestCode, permissions, grantResults, this);
    }

    private void rollbackAccountCreation(final long accountId) {
        if (restoreAccountId == -1) {
            DeckLog.log("Rolling back account creation for " + accountId);
            importAccountViewModel.deleteAccount(accountId);
        } else {
            DeckLog.log("Restore failed for " + accountId + ". Not deleting account.");
        }
        runOnUiThreadIfActivityStarted(() -> binding.addButton.setEnabled(true));
        restoreWifiPref();
        resetAvatar();
    }

    private void resetAvatar() {
        runOnUiThreadIfActivityStarted(() ->
                Glide
                        .with(binding.image.getContext())
                        .load(R.mipmap.ic_launcher)
                        .into(binding.image)
        );
    }

    private void setAvatar(@NonNull Account account) {
        runOnUiThreadIfActivityStarted(() ->
                Glide
                        .with(binding.image.getContext())
                        .load(account.getAvatarUrl(binding.image.getWidth()))
                        .placeholder(R.mipmap.ic_launcher)
                        .error(R.mipmap.ic_launcher)
                        .into(binding.image)
        );
    }

    private void setStatusText(@StringRes int statusText) {
        setStatusText(getString(statusText));
    }

    private void setStatusText(String statusText) {
        runOnUiThreadIfActivityStarted(() -> {
            binding.updateDeckButton.setVisibility(View.GONE);
            binding.progressCircular.setVisibility(View.GONE);
            binding.progressText.setText(statusText);
        });
    }

    @SuppressLint("ApplySharedPref")
    private CompletableFuture<Void> disableWifiPref() {
        return CompletableFuture.runAsync(() -> {
            DeckLog.info("--- Temporarily disable sync on wifi only setting");
            sharedPreferences.edit().putBoolean(prefKeyWifiOnly, false).commit();
        });
    }

    private void restoreWifiPref() {
        DeckLog.info("--- Restoring sync on wifi only setting");
        sharedPreferences
                .edit()
                .putBoolean(prefKeyWifiOnly, originalWifiOnlyValue)
                .apply();
    }

    public static Intent createIntent(@NonNull Context context) {
        return new Intent(context, ImportAccountActivity.class);
    }

    private void runOnUiThreadIfActivityStarted(Runnable runnable) {
        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
            runOnUiThread(runnable);
        }
    }
}
