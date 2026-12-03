package com.example.gym360.feature.dashboard;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.example.gym360.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Query;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class AdminDashboardMetricsController implements DefaultLifecycleObserver {
    private final AppCompatActivity activity;
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final String uid;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<ListenerRegistration> registrations = new ArrayList<>();
    private final Data products = new Data(), memberships = new Data(), orders = new Data();
    private final TextView low, active, expiring, pending, ready, status, empty;
    private final LinearLayout preview;
    private final MaterialButton more;
    private final List<StockAlert> alerts = new ArrayList<>();
    private AlertDialog allDialog;
    private LinearLayout allRows;
    private boolean started, visible, listening, authorized;
    private int generation;
    private final FirebaseAuth.AuthStateListener authListener = firebaseAuth -> {
        if (!sameSession()) {
            detach(true);
            render();
        }
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!listening || !sameSession())
                return;
            render();
            main.postDelayed(this, 60_000L);
        }
    };

    public AdminDashboardMetricsController(AppCompatActivity activity, boolean initiallyVisible,
                                           Runnable openInventory, Runnable openOrders) {
        this.activity = activity;
        this.visible = initiallyVisible;
        FirebaseUser user = auth.getCurrentUser();
        uid = user == null ? "" : user.getUid();
        low = activity.findViewById(R.id.tvAdminLowStock);
        active = activity.findViewById(R.id.tvAdminActiveMemberships);
        expiring = activity.findViewById(R.id.tvAdminExpiringMemberships);
        pending = activity.findViewById(R.id.tvAdminPendingOrders);
        ready = activity.findViewById(R.id.tvAdminReadyOrders);
        status = activity.findViewById(R.id.tvAdminMetricsStatus);
        empty = activity.findViewById(R.id.tvAdminAlertsEmpty);
        preview = activity.findViewById(R.id.llAdminStockAlerts);
        more = activity.findViewById(R.id.btnAdminStockAlertsMore);
        more.setOnClickListener(v -> showAllAlerts());
        activity.findViewById(R.id.cardAdminLowStock).setOnClickListener(v -> openInventory.run());
        activity.findViewById(R.id.cardAdminPendingOrders).setOnClickListener(v -> openOrders.run());
        activity.findViewById(R.id.cardAdminReadyOrders).setOnClickListener(v -> openOrders.run());
        render();
        activity.getLifecycle().addObserver(this);
    }

    public void setVisible(boolean value) {
        visible = value;
        if (started && visible)
            attach();
        else
            detach(false);
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        started = true;
        auth.addAuthStateListener(authListener);
        if (visible)
            attach();
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) {
        started = false;
        auth.removeAuthStateListener(authListener);
        detach(false);
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        detach(true);
        owner.getLifecycle().removeObserver(this);
    }

    private boolean sameSession() {
        FirebaseUser current = auth.getCurrentUser();
        return current != null && !uid.isEmpty() && uid.equals(current.getUid());
    }

    private void attach() {
        if (listening || !sameSession())
            return;
        listening = true;
        authorized = false;
        final int token = ++generation;
        // The admin role must have been verified against the server at least once in
        // this controller.
        // Cached data from a previous account is not rendered on first open.
        products.stale = memberships.stale = orders.stale = true;
        render();
        registrations.add(db.collection("admin_users").document(uid)
                .addSnapshotListener(MetadataChanges.INCLUDE, (doc, error) -> {
                    if (!current(token))
                        return;
                    if (error != null) {
                        if (isDenied(error))
                            deny("Sin autorización administrativa.");
                        else {
                            status.setText("No se pudo verificar la sesión administrativa.");
                            status.setVisibility(View.VISIBLE);
                        }
                        return;
                    }
                    if (doc == null)
                        return;
                    if (doc.getMetadata().isFromCache()) {
                        if (!authorized) {
                            status.setText("Esperando conexión para verificar el acceso administrativo.");
                            status.setVisibility(View.VISIBLE);
                        }
                        return;
                    }
                    if (!doc.exists()) {
                        deny("Sin autorización administrativa.");
                        return;
                    }
                    if (!authorized) {
                        authorized = true;
                        subscribe(token);
                    }
                }));
    }

    private void deny(String message) {
        detach(true);
        render();
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private void subscribe(int token) {
        listen(db.collection("products").whereEqualTo("isActive", true), products, token);
        listen(db.collection("user_memberships"), memberships, token);
        listen(db.collection("orders").whereIn("status", Arrays.asList("PENDING", "READY")), orders, token);
        main.removeCallbacks(tick);
        main.postDelayed(tick, 60_000L);
    }

    private boolean current(int token) {
        return listening && generation == token && sameSession();
    }

    private void listen(Query query, Data data, int token) {
        registrations.add(query.addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
            if (!current(token) || !authorized)
                return;
            if (error != null) {
                if (isDenied(error)) {
                    deny("Sin autorización para consultar métricas.");
                    return;
                }
                data.error = true;
                data.stale = true;
                render();
                return;
            }
            if (snapshot == null)
                return;
            boolean cache = snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites();
            if (!cache || !snapshot.isEmpty() || data.known) {
                data.rows = new ArrayList<>(snapshot.getDocuments());
                data.known = true;
            }
            data.error = false;
            data.stale = cache;
            render();
        }));
    }

    private static boolean isDenied(Exception error) {
        if (!(error instanceof FirebaseFirestoreException))
            return false;
        FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) error).getCode();
        return code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                || code == FirebaseFirestoreException.Code.UNAUTHENTICATED;
    }

    private void detach(boolean clear) {
        generation++;
        listening = false;
        authorized = false;
        main.removeCallbacks(tick);
        for (ListenerRegistration registration : registrations)
            registration.remove();
        registrations.clear();
        if (allDialog != null)
            allDialog.dismiss();
        products.stale = memberships.stale = orders.stale = true;
        if (clear) {
            products.clear();
            memberships.clear();
            orders.clear();
            alerts.clear();
        }
    }

    private void render() {
        if (!sameSession()) {
            products.clear();
            memberships.clear();
            orders.clear();
        }
        alerts.clear();
        int invalid = 0;
        for (DocumentSnapshot doc : products.rows) {
            Object stock = doc.get("stock");
            if (!(stock instanceof Long) || (Long) stock < 0) {
                invalid++;
                continue;
            }
            long qty = (Long) stock;
            if (AdminDashboardMetrics.lowStock(Boolean.TRUE.equals(doc.get("isActive")), qty)) {
                String name = string(doc, "name");
                alerts.add(new StockAlert(doc.getId(),
                        name == null || name.trim().isEmpty() ? "Producto sin nombre" : name, qty));
            }
        }
        alerts.sort(Comparator.comparingLong((StockAlert a) -> a.qty)
                .thenComparing(a -> a.name, String.CASE_INSENSITIVE_ORDER).thenComparing(a -> a.id));
        low.setText(value(products, alerts.size()));
        int activeCount = 0, due = 0;
        LocalDate today = LocalDate.now(AdminDashboardMetrics.ZONE);
        for (DocumentSnapshot doc : memberships.rows) {
            Object expiry = doc.get("expiresOnExclusive");
            long days = AdminDashboardMetrics.daysLeft(expiry instanceof String ? (String) expiry : null, today);
            if (days == Long.MIN_VALUE) {
                invalid++;
                continue;
            }
            if (AdminDashboardMetrics.active(days))
                activeCount++;
            if (AdminDashboardMetrics.expiring(days))
                due++;
        }
        active.setText(value(memberships, activeCount));
        expiring.setText(value(memberships, due));
        int pendingCount = 0, readyCount = 0;
        for (DocumentSnapshot doc : orders.rows) {
            String source = string(doc, "source"), orderStatus = string(doc, "status");
            if (AdminDashboardMetrics.pending(source, orderStatus))
                pendingCount++;
            if (AdminDashboardMetrics.ready(source, orderStatus))
                readyCount++;
        }
        pending.setText(value(orders, pendingCount));
        ready.setText(value(orders, readyCount));
        fillAlerts(preview, Math.min(AdminDashboardMetrics.PREVIEW_LIMIT, alerts.size()));
        empty.setVisibility(alerts.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(!products.known ? "Alertas aún no disponibles."
                : products.stale ? "Sin alertas en la copia disponible." : "No hay productos activos con stock bajo.");
        more.setVisibility(alerts.size() > AdminDashboardMetrics.PREVIEW_LIMIT ? View.VISIBLE : View.GONE);
        more.setText("Ver todas las alertas (" + alerts.size() + ")");
        if (allRows != null)
            fillAlerts(allRows, alerts.size());
        String message = "";
        if (products.error || memberships.error || orders.error)
            message = "No se pudieron actualizar todos los indicadores.";
        else if (!products.known || !memberships.known || !orders.known)
            message = "Consultando indicadores… Los datos no disponibles se muestran con —.";
        else if (products.stale || memberships.stale || orders.stale)
            message = "Mostrando última información disponible; puede estar incompleta o desactualizada.";
        if (invalid > 0)
            message += (message.isEmpty() ? "" : "\n") + invalid + " registros con datos inválidos no incluidos.";
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static String string(DocumentSnapshot doc, String field) {
        Object value = doc.get(field);
        return value instanceof String ? (String) value : "";
    }

    private static String value(Data data, int n) {
        return data.known ? String.valueOf(n) : "—";
    }

    private void fillAlerts(LinearLayout container, int limit) {
        container.removeAllViews();
        for (int i = 0; i < limit; i++) {
            StockAlert alert = alerts.get(i);
            View row = LayoutInflater.from(activity).inflate(R.layout.item_admin_stock_alert, container, false);
            ((TextView) row.findViewById(R.id.tvAdminStockAlertTitle))
                    .setText((alert.qty == 0 ? "Agotado: " : "Stock bajo: ") + alert.name);
            ((TextView) row.findViewById(R.id.tvAdminStockAlertQuantity))
                    .setText(alert.qty == 1 ? "1 unidad" : alert.qty + " unidades");
            container.addView(row);
        }
    }

    private void showAllAlerts() {
        if (!sameSession() || alerts.isEmpty())
            return;
        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_admin_stock_alerts, null);
        allRows = root.findViewById(R.id.llAdminAllStockAlerts);
        fillAlerts(allRows, alerts.size());
        allDialog = new MaterialAlertDialogBuilder(activity).setView(root).create();
        root.findViewById(R.id.btnAdminAlertsClose).setOnClickListener(v -> allDialog.dismiss());
        allDialog.setOnDismissListener(d -> {
            allDialog = null;
            allRows = null;
        });
        allDialog.show();
        if (allDialog.getWindow() != null)
            allDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    }

    private static final class Data {
        List<DocumentSnapshot> rows = new ArrayList<>();
        boolean known, stale = true, error;

        void clear() {
            rows.clear();
            known = false;
            stale = true;
            error = false;
        }
    }

    private static final class StockAlert {
        final String id, name;
        final long qty;

        StockAlert(String id, String name, long qty) {
            this.id = id;
            this.name = name;
            this.qty = qty;
        }
    }
}
