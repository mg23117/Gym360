package com.example.gym360.feature.home;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;

import com.example.gym360.feature.attendances.ClientAttendancesFragment;
import com.example.gym360.feature.auth.LoginActivity;
import com.example.gym360.feature.profile.ProfileFragment;
import com.example.gym360.R;
import com.example.gym360.feature.exercises.ExerciseCatalogFragment;
import com.example.gym360.feature.memberships.ClientMembershipsFragment;
import com.example.gym360.feature.store.ClientOrdersFragment;
import com.example.gym360.feature.store.StoreCartFragment;
import com.example.gym360.feature.store.StoreCatalogFragment;
import com.example.gym360.feature.wallet.ClientWalletFragment;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.example.gym360.data.sync.AttendanceSyncScheduler;
import com.google.firebase.auth.FirebaseUser;

public class HomeActivity extends AppCompatActivity {

    private DrawerLayout drawerLayout;
    private MaterialToolbar topAppBar;
    private NavigationView navigationView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        drawerLayout = findViewById(R.id.drawerLayout);
        topAppBar = findViewById(R.id.topAppBar);
        navigationView = findViewById(R.id.navigationView);

        // Abrir el SideNav al tocar el icono de hamburguesa
        topAppBar.setNavigationOnClickListener(v -> drawerLayout.openDrawer(GravityCompat.START));

        // Cargar el HomeFragment por defecto al iniciar
        if (savedInstanceState == null) {
            showFragment(new HomeFragment(), "Inicio");
            navigationView.setCheckedItem(R.id.nav_home);
        }

        // Manejar los clics del menú
        navigationView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) showFragment(new HomeFragment(), "Inicio");
            else if (id == R.id.nav_memberships) openMemberships();
            else if (id == R.id.nav_attendance) openAttendances();
            else if (id == R.id.nav_wallet) openWallet();
            else if (id == R.id.nav_exercises) openExercises();
            else if (id == R.id.nav_store) openStore();
            else if (id == R.id.nav_cart) openCart();
            else if (id == R.id.nav_orders) openOrders();
            else if (id == R.id.nav_profile) showFragment(new ProfileFragment(), "Mi Perfil");
            else if (id == R.id.nav_logout) showLogoutConfirmation();
            else {
                Toast.makeText(this, "Este módulo se habilitará próximamente", Toast.LENGTH_SHORT).show();
                drawerLayout.closeDrawer(GravityCompat.START);
                return false;
            }
            drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }

    // Método reutilizable para cambiar fragments y actualizar el título de la Toolbar
    public void showFragment(Fragment fragment, String title) {
        topAppBar.setTitle(title);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.clientFragmentContainer, fragment)
                .commit();
    }

    public void showLogoutConfirmation() {
        new AlertDialog.Builder(this)
                .setTitle("Cerrar sesión")
                .setMessage("¿Estás seguro de que deseas cerrar sesión?")
                .setNegativeButton("Cancelar", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("Cerrar sesión", (dialog, which) -> {
                    // Cancelar trabajos de asistencias asociados a la sesión actual.
                    FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
                    if (current != null) {
                        AttendanceSyncScheduler.cancel(this, current.getUid());
                    }
                    // Cerrar la sesión de Firebase.
                    FirebaseAuth.getInstance().signOut();
                    // No borrar Gym360Prefs: el usuario decidió recordar credenciales.
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                }).show();
    }

    public void openMemberships() {
        navigationView.setCheckedItem(R.id.nav_memberships);
        showFragment(new ClientMembershipsFragment(), "Membresías");
    }

    public void openStore() {
        navigationView.setCheckedItem(R.id.nav_store);
        showFragment(StoreCatalogFragment.newInstance(false), "Tienda");
    }

    public void openExercises() {
        navigationView.setCheckedItem(R.id.nav_exercises);
        showFragment(ExerciseCatalogFragment.newInstance(false), "Ejercicios");
    }

    public void openCart() {
        navigationView.setCheckedItem(R.id.nav_cart);
        showFragment(new StoreCartFragment(), "Carrito de compras");
    }

    public void openOrders() {
        navigationView.setCheckedItem(R.id.nav_orders);
        showFragment(new ClientOrdersFragment(), "Mis pedidos");
    }

    // Abre el módulo de asistencias del cliente. Actualiza la opción seleccionada del menú lateral y reemplaza el contenido del FragmentContainerView.
    public void openAttendances() {
        navigationView.setCheckedItem(R.id.nav_attendance);
        showFragment(new ClientAttendancesFragment(), "Asistencias");
    }

    public void openWallet() {
        navigationView.setCheckedItem(R.id.nav_wallet);
        showFragment(new ClientWalletFragment(), "Mi billetera");
    }
}