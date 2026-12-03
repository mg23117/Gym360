package com.example.gym360.feature.exercises;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.*;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.*;
import com.example.gym360.R;
import com.example.gym360.data.local.entity.ExerciseEntity;
import com.example.gym360.data.repository.ExerciseRepositoryImpl;
import com.example.gym360.data.utils.StoreNetworkState;
import com.example.gym360.domain.model.Exercise;
import com.google.android.material.chip.*;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.ListenerRegistration;
import java.text.Normalizer;
import java.util.*;

public final class ExerciseCatalogFragment extends Fragment {
    private boolean admin, serverCache = true, loaded = false;
    private String uid, category = "Todas", remoteError;
    private ExerciseRepositoryImpl repo;
    private ListenerRegistration registration;
    private ExerciseAdapter adapter;
    private final List<Exercise> all = new ArrayList<>();
    private int pending, failed;
    private TextView count, empty, offline;
    private EditText search;
    private Spinner sort;
    private ExerciseEditor editor, picker;
    private ConnectivityManager network;
    private ConnectivityManager.NetworkCallback networkCallback;
    private final ActivityResultLauncher<String> imagePicker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> selected(uri, false));
    private final ActivityResultLauncher<String> videoPicker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> selected(uri, true));
    private final ActivityResultLauncher<String> notifications = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
            });

    public static ExerciseCatalogFragment newInstance(boolean admin) {
        ExerciseCatalogFragment f = new ExerciseCatalogFragment();
        Bundle b = new Bundle();
        b.putBoolean("admin", admin);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle state) {
        return i.inflate(R.layout.fragment_exercise_catalog, p, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        admin = getArguments() != null && getArguments().getBoolean("admin");
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            ((TextView) v.findViewById(R.id.tvExerciseEmpty)).setText("Inicia sesión para consultar ejercicios.");
            return;
        }
        uid = user.getUid();
        repo = new ExerciseRepositoryImpl(requireContext(), uid, admin);
        count = v.findViewById(R.id.tvExerciseCount);
        empty = v.findViewById(R.id.tvExerciseEmpty);
        offline = v.findViewById(R.id.tvExerciseOffline);
        search = v.findViewById(R.id.etExerciseSearch);
        sort = v.findViewById(R.id.spExerciseSort);
        TextInputLayout searchBox = v.findViewById(R.id.tilExerciseSearch);
        v.findViewById(R.id.btnExerciseSearch).setOnClickListener(w -> {
            boolean show = searchBox.getVisibility() != View.VISIBLE;
            searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show)
                search.setText("");
        });
        RecyclerView list = v.findViewById(R.id.recyclerExerciseItems);
        list.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        adapter = new ExerciseAdapter(admin, new ExerciseAdapter.Actions() {
            public void details(Exercise e) {
                if (ExerciseRepositoryImpl.same(uid))
                    ExerciseDetails.show(ExerciseCatalogFragment.this, e, admin ? () -> openEditor(e) : null);
            }

            public void edit(Exercise e) {
                openEditor(e);
            }

            public void more(Exercise e, View anchor) {
                openActions(e, anchor);
            }
        });
        list.setAdapter(adapter);
        sort.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item,
                new String[] { "Nombre A-Z", "Nombre Z-A", "Músculo A-Z" }));
        sort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View w, int pos, long id) {
                filter();
            }

            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                filter();
            }

            public void afterTextChanged(Editable e) {
            }
        });
        ChipGroup chips = v.findViewById(R.id.groupExerciseCategories);
        List<String> cats = new ArrayList<>();
        cats.add("Todas");
        cats.addAll(Arrays.asList(Exercise.CATEGORIES));
        for (String c : cats) {
            Chip chip = new Chip(requireContext());
            chip.setId(View.generateViewId());
            chip.setText(c);
            chip.setCheckable(true);
            int[][] states = { { android.R.attr.state_checked }, {} };
            chip.setChipBackgroundColor(
                    new ColorStateList(states, new int[] { ContextCompat.getColor(requireContext(), R.color.gym_pink),
                            ContextCompat.getColor(requireContext(), R.color.app_surface) }));
            chip.setTextColor(
                    new ColorStateList(states, new int[] { ContextCompat.getColor(requireContext(), R.color.white),
                            ContextCompat.getColor(requireContext(), R.color.text_primary) }));
            chip.setCheckedIconVisible(false);
            chips.addView(chip);
            if (c.equals(category))
                chips.check(chip.getId());
            chip.setOnClickListener(w -> {
                category = c;
                filter();
            });
        }
        View add = v.findViewById(R.id.fabExerciseAdd);
        add.setVisibility(admin ? View.VISIBLE : View.GONE);
        add.setOnClickListener(w -> openEditor(null));
        repo.observe().observe(getViewLifecycleOwner(), rows -> {
            if (!ExerciseRepositoryImpl.same(uid))
                return;
            all.clear();
            pending = failed = 0;
            for (ExerciseEntity row : rows) {
                try {
                    Exercise e = Exercise.from(row);
                    if (admin || e.active)
                        all.add(e);
                    if ("PENDING".equals(row.syncState))
                        pending++;
                    if ("ERROR".equals(row.syncState))
                        failed++;
                } catch (IllegalArgumentException ignored) {
                }
            }
            loaded = true;
            filter();
            status();
        });
        if (admin && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            android.content.SharedPreferences p = requireContext().getSharedPreferences("Gym360NotificationPermissions",
                    0);
            if (!p.getBoolean("asked", false)) {
                p.edit().putBoolean("asked", true).apply();
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (repo == null)
            return;
        registration = repo.listen((cache, error) -> {
            if (getView() == null)
                return;
            serverCache = cache;
            remoteError = error;
            status();
            if (!cache)
                filter();
        });
        repo.resumePending();
        network = (ConnectivityManager) requireContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        if (network != null) {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    updateNetwork();
                }

                @Override
                public void onLost(Network n) {
                    updateNetwork();
                }

                @Override
                public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
                    updateNetwork();
                }
            };
            try {
                network.registerDefaultNetworkCallback(networkCallback);
            } catch (SecurityException ex) {
                networkCallback = null;
            }
        }
        status();
    }

    private void updateNetwork() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (getView() != null) {
                status();
                if (StoreNetworkState.online(requireContext()))
                    filter();
            }
        });
    }

    @Override
    public void onStop() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
        if (network != null && networkCallback != null) {
            network.unregisterNetworkCallback(networkCallback);
            networkCallback = null;
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (editor != null)
            editor.close();
        editor = picker = null;
        repo = null;
        adapter = null;
        super.onDestroyView();
    }

    private static String normalized(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private void filter() {
        if (adapter == null || search == null || sort == null)
            return;
        String query = normalized(search.getText().toString().trim());
        List<Exercise> result = new ArrayList<>();
        for (Exercise e : all) {
            if (!category.equals("Todas") && !category.equals(e.category))
                continue;
            String text = normalized(
                    e.name + " " + e.muscles + " " + e.category + " " + e.equipment + " " + e.location);
            boolean match = true;
            for (String word : query.split("\\s+"))
                if (!text.contains(word)) {
                    match = false;
                    break;
                }
            if (match)
                result.add(e);
        }
        Comparator<Exercise> byName = Comparator.comparing(e -> normalized(e.name));
        if (sort.getSelectedItemPosition() == 1)
            byName = byName.reversed();
        else if (sort.getSelectedItemPosition() == 2)
            byName = Comparator.comparing((Exercise e) -> normalized(e.muscles)).thenComparing(byName);
        result.sort(byName.thenComparing(e -> e.id));
        adapter.submit(result);
        count.setText(result.size() + " ejercicio(s)");
        empty.setText(loaded ? "No hay ejercicios para mostrar" : "Cargando ejercicios…");
        empty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void status() {
        if (offline == null || getView() == null)
            return;
        String message = "";
        boolean connected = StoreNetworkState.online(requireContext());
        if (remoteError != null)
            message = "No se pudo consultar el servidor: " + remoteError;
        else if (!connected || serverCache)
            message = "Sin datos actuales del servidor; mostrando copia local."
                    + (pending > 0 ? " " + pending + " cambio(s) pendientes de sincronizar." : "");
        else if (pending > 0)
            message = pending + " cambio(s) pendientes de confirmar.";
        if (failed > 0)
            message += (message.isEmpty() ? "" : "\n") + failed
                    + " cambio(s) rechazados. Edita y guarda de nuevo el ejercicio para reintentar.";
        offline.setText(message);
        offline.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void openEditor(Exercise e) {
        if (!admin || !ExerciseRepositoryImpl.same(uid) || repo == null)
            return;
        editor = new ExerciseEditor(this, repo, e);
        editor.show();
    }

    void pick(ExerciseEditor target, boolean video) {
        if (editor != target)
            return;
        picker = target;
        if (video)
            videoPicker.launch("video/mp4");
        else
            imagePicker.launch("image/*");
    }

    private void selected(Uri uri, boolean video) {
        ExerciseEditor target = picker;
        picker = null;
        if (uri != null && target != null && target == editor && target.isOpen())
            target.upload(uri, video);
    }

    private void openActions(Exercise e, View anchor) {
        if (!admin || !ExerciseRepositoryImpl.same(uid))
            return;
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(e.active ? "Desactivar ejercicio" : "Reactivar ejercicio");
        menu.setOnMenuItemClickListener(item -> {
            ExerciseDialog dialog = new ExerciseDialog(this, e.active ? "Desactivar ejercicio" : "Reactivar ejercicio",
                    "Confirmar", "Cancelar");
            dialog.message(e.active ? "El ejercicio dejará de aparecer para los clientes."
                    : "El ejercicio volverá a estar disponible para los clientes.");
            dialog.positive.setOnClickListener(v -> {
                dialog.positive.setEnabled(false);
                ExerciseEntity copy = new ExerciseEntity();
                copy.id = e.id;
                copy.payload = e.json();
                Exercise changed = Exercise.from(copy);
                changed.active = !e.active;
                repo.save(changed, error -> {
                    if (!dialog.dialog.isShowing())
                        return;
                    if (error == null)
                        dialog.dialog.dismiss();
                    else {
                        dialog.positive.setEnabled(true);
                        dialog.message(error);
                    }
                });
            });
            dialog.show();
            return true;
        });
        menu.show();
    }
}
