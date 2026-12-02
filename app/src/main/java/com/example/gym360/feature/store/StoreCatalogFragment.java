package com.example.gym360.feature.store;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.app.Activity;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.HomeActivity;
import com.example.gym360.R;
import com.example.gym360.data.local.entity.StoreProductEntity;
import com.example.gym360.data.utils.StoreImageUploader;
import com.example.gym360.domain.model.StoreProduct;
import com.example.gym360.data.repository.StoreRepository;
import com.example.gym360.data.sync.StoreSyncNotifier;
import com.example.gym360.data.utils.StoreNetworkState;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Es el mismo catálogo para los cliente y admins: muestra detalles, búsqueda, categorías y CRUD
 */
public final class StoreCatalogFragment extends Fragment {
    private static final String ARG_ADMIN = "admin";

    public static StoreCatalogFragment newInstance(boolean admin) {
        StoreCatalogFragment f = new StoreCatalogFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_ADMIN, admin);
        f.setArguments(args);
        return f;
    }

    private boolean admin;
    private StoreRepository repo;
    private StoreProductAdapter adapter;
    private ListenerRegistration listener;
    private ListenerRegistration cartListener;
    private int productPending = 0;
    private int cartPending = 0;
    private List<StoreProduct> all = new ArrayList<>();
    private String category = "Todas";
    private Integer lastPendingCount = null;
    private TextView count, empty, offline;
    private EditText search;
    private Spinner sort;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback connectivityCallback;
    private boolean waitingAfterOffline;
    private boolean catalogError;
    private StoreProductEditor editor;
    private StoreProductEditor photoEditor;
    private final ActivityResultLauncher<String> requestNotifications = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
            });
    private final ActivityResultLauncher<String> pickPhoto = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                StoreProductEditor target = photoEditor;
                photoEditor = null;
                if (target != null && target == editor && target.isOpen()) target.onPhoto(uri);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_store_catalog, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        admin = getArguments() != null && getArguments().getBoolean(ARG_ADMIN, false);
        repo = new StoreRepository(requireContext());
        if (admin && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            SharedPreferences n = requireContext().getSharedPreferences("Gym360NotificationPermissions",
                    0);
            if (!n.getBoolean("asked", false)) {
                n.edit().putBoolean("asked", true).apply();
                requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        count = view.findViewById(R.id.tvStoreCount);
        empty = view.findViewById(R.id.tvStoreEmpty);
        offline = view.findViewById(R.id.tvStoreOffline);
        search = view.findViewById(R.id.etStoreSearch);
        sort = view.findViewById(R.id.spStoreSort);
        ((TextView) view.findViewById(R.id.tvStoreTitle)).setText(admin ? "Filtros" : "Tienda Gym360");
        ImageButton cart = view.findViewById(R.id.btnStoreCart);
        cart.setVisibility(admin ? View.GONE : View.VISIBLE);
        cart.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).showFragment(new StoreCartFragment(), "Carrito de compras");
            }
        });
        TextInputLayout searchBox = view.findViewById(R.id.tilStoreSearch);
        view.findViewById(R.id.btnStoreSearch).setOnClickListener(v -> {
            boolean show = searchBox.getVisibility() != View.VISIBLE;
            searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show)
                search.setText("");
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                filter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        String[] modes = { "Nombre A-Z", "Nombre Z-A", "Precio: menor a mayor", "Precio: mayor a menor" };
        sort.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, modes));
        sort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                filter();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> p) {
            }
        });
        ChipGroup chips = view.findViewById(R.id.groupStoreCategories);
        for (String cat : StoreRepository.CATEGORIES) {
            Chip chip = new Chip(requireContext());
            chip.setText(cat);
            chip.setCheckable(true);
            int[][] states = {{android.R.attr.state_checked}, {}};
            chip.setChipBackgroundColor(new ColorStateList(states, new int[]{
                    ContextCompat.getColor(requireContext(), R.color.gym_pink),
                    ContextCompat.getColor(requireContext(), R.color.app_surface)}));
            chip.setTextColor(new ColorStateList(states, new int[]{
                    ContextCompat.getColor(requireContext(), R.color.white),
                    ContextCompat.getColor(requireContext(), R.color.text_primary)}));
            chip.setCheckedIconVisible(false);
            chip.setChecked(cat.equals("Todas"));
            chip.setOnClickListener(v -> {
                category = cat;
                filter();
            });
            chips.addView(chip);
        }
        RecyclerView list = view.findViewById(R.id.recyclerStoreProducts);
        list.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        adapter = new StoreProductAdapter(admin, new StoreProductAdapter.Listener() {
            @Override
            public void detail(StoreProduct p) {
                StoreProductDetails.show(StoreCatalogFragment.this, p, admin,
                        () -> {
                            if (admin)
                                openEditor(p);
                            else
                                addCart(p);
                        });
            }

            @Override
            public void action(StoreProduct p) {
                if (admin)
                    openEditor(p);
                else
                    addCart(p);
            }

            @Override public void more(StoreProduct p, View anchor) {
                if (admin) openAdminActions(p, anchor);
            }
        });
        list.setAdapter(adapter);
        FloatingActionButton add = view.findViewById(R.id.fabStoreAddProduct);
        add.setVisibility(admin ? View.VISIBLE : View.GONE);
        add.setOnClickListener(v -> openEditor(null));
        repo.observeProducts().observe(getViewLifecycleOwner(), rows -> {
            List<StoreProduct> next = new ArrayList<>();
            if (rows != null)
                for (StoreProductEntity e : rows) {
                    StoreProduct p = StoreProduct.fromLocal(e);
                    if (admin || p.active)
                        next.add(p);
                }
            all = next;
            filter();
        });
        listener = repo.listenProducts(admin, new StoreRepository.CatalogCallback() {
            @Override
            public void onState(boolean fromCache, int pending) {
                if (!isAdded() || getView() == null)
                    return;
                catalogError = false;
                productPending = pending;
                renderOfflineNotice();
            }

            @Override
            public void onError(String error) {
                if (isAdded() && getView() != null) {
                    catalogError = true;
                    renderOfflineNotice();
                }
            }
        });
        if (admin) observeNetwork();
        if (!admin) {
            cartListener = repo.listenCart(StoreRepository.currentUid(), (cache, pending) -> {
                if (!isAdded() || getView() == null)
                    return;
                cartPending = pending;
                renderOfflineNotice();
            });
        }
    }

    private void observeNetwork() {
        connectivity = (ConnectivityManager) requireContext()
                .getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity == null) return;
        connectivityCallback = new ConnectivityManager.NetworkCallback() {
            private void refresh() {
                Activity activity = getActivity();
                if (activity != null) activity.runOnUiThread(() -> {
                    if (connectivityCallback == this && getView() != null) renderOfflineNotice();
                });
            }
            @Override public void onAvailable(Network network) { refresh(); }
            @Override public void onLost(Network network) { refresh(); }
            @Override public void onCapabilitiesChanged(Network network,
                                                        NetworkCapabilities capabilities) { refresh(); }
        };
        try { connectivity.registerDefaultNetworkCallback(connectivityCallback); }
        catch (SecurityException e) { connectivityCallback = null; }
        renderOfflineNotice();
    }

    private void renderOfflineNotice() {
        if (!isAdded() || getView() == null || offline == null) return;
        boolean online = StoreNetworkState.online(requireContext());
        int pending = productPending + cartPending;
        if (!admin && lastPendingCount != null && lastPendingCount > 0 && pending == 0 && online) {
            StoreSyncNotifier.completed(requireContext());
        }
        lastPendingCount = pending;
        if (catalogError) {
            offline.setVisibility(View.VISIBLE);
            offline.setText("No se pudo actualizar el catálogo. Mostrando copia local.");
            return;
        }
        if (!online) waitingAfterOffline = true;
        if (online && pending == 0) waitingAfterOffline = false;
        boolean show = !online || (admin && waitingAfterOffline && pending > 0);
        offline.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            offline.setText(pending > 0
                    ? pending + (online ? " cambio(s) esperando confirmación del servidor." : " cambio(s) pendientes. Se sincronizarán al recuperar Internet.")
                    : (admin ? "Sin conexión: mostrando la última copia disponible. Los ajustes de stock requieren Internet."
                    : "Sin conexión: mostrando la última copia disponible. Los cobros requieren Internet."));
        }
    }

    private void filter() {
        if (adapter == null || search == null || sort == null)
            return;
        String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<StoreProduct> out = new ArrayList<>();
        for (StoreProduct p : all) {
            if (!"Todas".equals(category) && !p.category.equals(category))
                continue;
            if (!q.isEmpty() && !(p.name.toLowerCase(Locale.ROOT).contains(q) ||
                    p.category.toLowerCase(Locale.ROOT).contains(q) || p.id.toLowerCase(Locale.ROOT).contains(q)))
                continue;
            out.add(p);
        }
        int order = sort.getSelectedItemPosition();
        Comparator<StoreProduct> c;
        if (order == 1)
            c = (a, b) -> b.name.compareToIgnoreCase(a.name);
        else if (order == 2)
            c = Comparator.comparingLong(p -> p.priceCents);
        else if (order == 3)
            c = (a, b) -> Long.compare(b.priceCents, a.priceCents);
        else
            c = (a, b) -> a.name.compareToIgnoreCase(b.name);
        out.sort(c);
        adapter.submit(out);
        count.setText(out.size() + " productos");
        empty.setVisibility(out.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void addCart(StoreProduct p) {
        String uid = StoreRepository.currentUid();
        String pendingId = requireContext()
                .getSharedPreferences("Gym360PendingStoreOrders", Context.MODE_PRIVATE)
                .getString("pending_" + uid, "");
        if (!pendingId.isEmpty()) {
            toast("Primero confirma el resultado del pedido anterior desde el carrito.");
            return;
        }
        if (p.stock <= 0) {
            toast("Producto agotado");
            return;
        }
        repo.addToCart(StoreRepository.currentUid(), p.id, 1);
        toast("Agregado al carrito");
    }

    private StoreProduct latestProduct(String id) {
        for (StoreProduct p : all) if (p.id.equals(id)) return p;
        return null;
    }

    private void openEditor(@Nullable StoreProduct existing) {
        if (!admin || !isAdded() || getView() == null) return;
        if (editor != null && editor.isOpen()) return;
        editor = new StoreProductEditor(this, repo, existing,
                () -> existing == null ? null : latestProduct(existing.id), () -> {
            photoEditor = editor;
            pickPhoto.launch("image/*");
        });
        editor.show();
    }

    private void openAdminActions(StoreProduct p, View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, "Ajustar existencias");
        menu.getMenu().add(0, 2, 1, p.active ? "Desactivar producto" : "Reactivar producto");
        menu.setOnMenuItemClickListener(item -> {
            StoreProduct current = latestProduct(p.id);
            if (current == null) { toast("El producto ya no está disponible."); return true; }
            if (item.getItemId() == 1 || !current.active) {
                // El switch del editor permite reactivar explícitamente, sin reactivar al editar por defecto.
                openEditor(current);
                return true;
            }
            new MaterialAlertDialogBuilder(requireContext()).setTitle("Desactivar producto")
                    .setMessage("Se ocultará de la tienda. El stock y las ventas históricas se conservan.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Desactivar", (d, w) -> {
                        Context app = requireContext().getApplicationContext();
                        String uid = StoreRepository.currentUid();
                        boolean queued = !StoreNetworkState.online(app);
                        repo.softDelete(current, new StoreRepository.Callback() {
                            @Override public void onSuccess() {
                                if (!uid.equals(StoreRepository.currentUid())) return;
                                if (queued) StoreSyncNotifier.completed(app);
                                else toast("Producto desactivado");
                            }
                            @Override public void onError(String error) {
                                if (uid.equals(StoreRepository.currentUid())) toast("No se desactivó: " + error);
                            }
                        });
                        if (queued) toast("Desactivación en cola; se sincronizará al recuperar Internet.");
                    }).show();
            return true;
        });
        menu.show();
    }

    private void toast(String value) {
        if (isAdded())
            Toast.makeText(requireContext(), value, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onDestroyView() {
        if (connectivity != null && connectivityCallback != null) {
            connectivity.unregisterNetworkCallback(connectivityCallback);
        }
        connectivityCallback = null;
        connectivity = null;
        if (editor != null) editor.dismiss();
        editor = null;
        photoEditor = null;
        if (listener != null) {
            listener.remove();
            listener = null;
        }
        if (cartListener != null) {
            cartListener.remove();
            cartListener = null;
        }
        super.onDestroyView();
    }
}
