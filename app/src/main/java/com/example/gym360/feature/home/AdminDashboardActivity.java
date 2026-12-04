package com.example.gym360.feature.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.widget.NestedScrollView;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;

import com.example.gym360.feature.auth.LoginActivity;
import com.example.gym360.R;
import com.example.gym360.core.auth.AdminAttendanceSession;
import com.example.gym360.feature.dashboard.AdminDashboardMetricsController;
import com.example.gym360.feature.memberships.list.MembershipListFragment;
import com.example.gym360.feature.store.StoreCatalogFragment;
import com.example.gym360.feature.store.StoreOrdersFragment;
import com.example.gym360.feature.exercises.ExerciseCatalogFragment;
import com.example.gym360.feature.wallet.AdminWalletActivity;
import com.google.android.material.navigation.NavigationView;

import android.util.Log;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;

import android.widget.TextView;
import com.example.gym360.feature.attendances.admin.AdminAttendanceDashboardController;
import com.example.gym360.data.sync.AdminAttendanceSyncScheduler;
import com.google.firebase.auth.FirebaseUser;
import com.example.gym360.feature.attendances.admin.AdminAttendanceFragment;

import java.util.function.Supplier;

public class AdminDashboardActivity extends AppCompatActivity {

    private DrawerLayout drawerLayout;
    private NavigationView navigationView;
    private Toolbar toolbar;

    private NestedScrollView dashboardContent;

    private FragmentContainerView fragmentContainer;

    private AdminDashboardMetricsController metricsController;

    private AdminAttendanceDashboardController attendanceDashboardController; // Controlador del contador de asistencias del día actual.

    private static final String MEMBERSHIP_TAG = "membership_list";
    private static final String INVENTORY_TAG = "store_inventory";
    private static final String SALES_TAG = "store_orders";
    private static final String ATTENDANCE_TAG = "admin_attendance_list"; // Identificador del módulo administrativo de asistencias.
    private static final String EXERCISE_TAG = "exercise_catalog";
    private static final String ADMIN_BACKSTACK = "admin_module_navigation";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_dashboard);

        // Verificación temporal de Firebase
        if (FirebaseApp.getApps(this).isEmpty()) {
            Log.e("Gym360Firebase", "Firebase no está inicializado. Revisar Gradle y google-services.json");

        } else {
            FirebaseApp app = FirebaseApp.getInstance();

            Log.d("Gym360Firebase", "Firebase inicializado correctamente. Proyecto: " + app.getOptions().getProjectId());
        }

        initializeViews();
        setupToolbar();
        setupNavigation();
        setupFragmentNavigation();
        setupDrawerBackNavigation();
        setupAttendanceDashboard(); // Inicializar el contador dinámico de asistencias.
        setupDashboardQuickActions();  // Acceso directo a Gestión de Asistencias desde el resumen.
        setupMetrics();

    }

    private void initializeViews() {

        drawerLayout = findViewById(R.id.drawerLayout);
        navigationView = findViewById(R.id.navigationView);
        toolbar = findViewById(R.id.toolbar);

        dashboardContent = findViewById(R.id.dashboardContent);
        fragmentContainer = findViewById(
                R.id.adminFragmentContainer
        );
    }

    private void setupToolbar() {

        toolbar.setNavigationOnClickListener(v ->
                drawerLayout.openDrawer(navigationView)
        );
    }

    private void setupNavigation() {
        navigationView.setNavigationItemSelectedListener(item -> {
            int itemId = item.getItemId();

            if (itemId == R.id.nav_dashboard) {
                showDashboard();
            } else if (itemId == R.id.nav_memberships) {
                showMemberships();
            } else if (itemId == R.id.nav_attendance) {
                showAttendances();
            } else if (itemId == R.id.nav_logout) {
                drawerLayout.closeDrawer(navigationView);
                showLogoutConfirmation();
                /*return true;*/
                return false;
            } else if (itemId == R.id.nav_clients) {
                drawerLayout.closeDrawer(navigationView);
                startActivity(new Intent(this, AdminWalletActivity.class));
                return false;
            } else if (itemId == R.id.nav_exercises) {
                showExercises();
            } else if (itemId == R.id.nav_inventory) {
                showInventory();
            } else if (itemId == R.id.nav_sales) {
                showSalesAndOrders();
            } else {
                return false;
            }

            drawerLayout.closeDrawer(navigationView);
            return true;
        });
    }

    private void setupFragmentNavigation() {
        getSupportFragmentManager().addOnBackStackChangedListener(
                        this::updateContentVisibility
                );

        // Recuperar el estado al recrear la Activity.
        updateContentVisibility();
    }

    // Configura el contador de asistencias del panel administrativo, que obtiene los datos desde Room y mantiene actualizada la información mediante WorkManager.
    private void setupAttendanceDashboard() {
        FirebaseUser admin = FirebaseAuth.getInstance().getCurrentUser();

        TextView attendanceCounter = findViewById(R.id.tvAdminTodayAttendances);

        if (admin == null) {
            attendanceCounter.setText("—");
            return;
        }

        attendanceDashboardController = new AdminAttendanceDashboardController(this, this, attendanceCounter, admin.getUid());
    }

    // Configura los accesos directos de las tarjetas del panel administrativo.
    private void setupDashboardQuickActions() {
        // Abrir Gestión de Asistencias al tocar cualquier parte de la tarjeta Asistencias hoy.
        findViewById(R.id.cardAdminTodayAttendances).setOnClickListener(v -> showAttendances());
    }

    private void setupMetrics() {
        metricsController = new AdminDashboardMetricsController(this,
                dashboardContent.getVisibility() == View.VISIBLE, this::showInventory, this::showSalesAndOrders);
    }


    private void setupDrawerBackNavigation() {
        // Si el drawer está visible, Atrás lo cierra antes de abandonar el módulo.
        // Cuando está cerrado, FragmentManager conserva el manejo normal de Atrás.
        OnBackPressedCallback drawerBack = new OnBackPressedCallback(
                drawerLayout.isDrawerVisible(navigationView)) {
            @Override
            public void handleOnBackPressed() {
                drawerLayout.closeDrawer(navigationView);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, drawerBack);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerSlide(View drawerView, float slideOffset) {
                if (drawerView == navigationView) {
                    drawerBack.setEnabled(slideOffset > 0f);
                }
            }

            @Override
            public void onDrawerOpened(View drawerView) {
                if (drawerView == navigationView) drawerBack.setEnabled(true);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                if (drawerView == navigationView) drawerBack.setEnabled(false);
            }
        });
    }

    private void showMemberships() {
        showAdminFragment(MEMBERSHIP_TAG, MembershipListFragment::new);
    }

    private void showAttendances() {
        showAdminFragment(ATTENDANCE_TAG, AdminAttendanceFragment::new);
    }

    private void showInventory() {
        showAdminFragment(INVENTORY_TAG, () -> StoreCatalogFragment.newInstance(true));
    }

    private void showExercises() {
        showAdminFragment(EXERCISE_TAG, () -> ExerciseCatalogFragment.newInstance(true));
    }

    private void showSalesAndOrders() {
        showAdminFragment(SALES_TAG, StoreOrdersFragment::new);
    }

    private void showDashboard() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()) return;

        fragmentManager.executePendingTransactions();
        fragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        updateContentVisibility();
    }

    private void showAdminFragment(String tag, Supplier<Fragment> factory) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()) return;

        // Resolver transacciones anteriores antes de comprobar el destino actual.
        fragmentManager.executePendingTransactions();
        Fragment currentFragment = fragmentManager.findFragmentById(R.id.adminFragmentContainer);
        if (currentFragment != null && tag.equals(currentFragment.getTag())) {
            updateContentVisibility();
            return;
        }

        fragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        fragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.adminFragmentContainer, factory.get(), tag)
                .addToBackStack(ADMIN_BACKSTACK)
                .commit();
        fragmentManager.executePendingTransactions();
    }

    private void updateContentVisibility() {
        Fragment fragment = getSupportFragmentManager().findFragmentById(R.id.adminFragmentContainer);
        boolean showingFragment = fragment != null;
        dashboardContent.setVisibility(showingFragment ? View.GONE : View.VISIBLE);
        fragmentContainer.setVisibility(showingFragment ? View.VISIBLE : View.GONE);

        if (metricsController != null) metricsController.setVisible(!showingFragment);

        if (fragment == null) {
            toolbar.setTitle("Panel Administrativo");
            navigationView.setCheckedItem(R.id.nav_dashboard);
        } else if (fragment instanceof MembershipListFragment) {
            toolbar.setTitle("Membresías");
            navigationView.setCheckedItem(R.id.nav_memberships);
        } else if (fragment instanceof AdminAttendanceFragment) {
            toolbar.setTitle("Gestión de Asistencias");
            navigationView.setCheckedItem(R.id.nav_attendance);
        } else if (fragment instanceof ExerciseCatalogFragment) {
            toolbar.setTitle("Gestión de Ejercicios");
            navigationView.setCheckedItem(R.id.nav_exercises);
        } else if (fragment instanceof StoreCatalogFragment) {
            toolbar.setTitle("Gestión de Inventario");
            navigationView.setCheckedItem(R.id.nav_inventory);
        } else if (fragment instanceof StoreOrdersFragment) {
            toolbar.setTitle("Ventas y pedidos");
            navigationView.setCheckedItem(R.id.nav_sales);
        }
    }

    private void showLogoutConfirmation() {
        new AlertDialog.Builder(this)
                .setTitle("Cerrar sesión")
                .setMessage("¿Estás seguro de que deseas cerrar sesión?")
                .setNegativeButton("Cancelar", (dialog, which) -> {dialog.dismiss();})
                .setPositiveButton("Cerrar sesión", (dialog, which) -> {logout();})
                .show();
    }


    // Activa la sincronización del contador mientras la Activity administrativa permanece visible.
    @Override
    protected void onStart() {
        super.onStart();
        if (attendanceDashboardController != null) {
            attendanceDashboardController.start();
        }
    }

    // Detiene los listeners al abandonar la Activity.
    @Override
    protected void onStop() {
        if (attendanceDashboardController != null) {
            attendanceDashboardController.stop();
        }
        super.onStop();
    }


    private void logout() {
        // Revocar la autorización administrativa local.
        AdminAttendanceSession.clear();

        if (attendanceDashboardController != null) { // Detener la observación de información administrativa.
            attendanceDashboardController.stop();
        }

        FirebaseUser admin = FirebaseAuth.getInstance().getCurrentUser(); // Cancelar trabajos asociados al administrador actual.

        if (admin != null) {
            AdminAttendanceSyncScheduler.cancel(this, admin.getUid());
        }

        // Finalizar la sesión de Firebase Authentication.
        FirebaseAuth.getInstance().signOut();
        // Regresar a LoginActivity.
        Intent intent = new Intent(AdminDashboardActivity.this, LoginActivity.class);
        // Eliminar las Activities anteriores del historial.
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

}
