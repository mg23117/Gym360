package com.example.gym360.feature.store;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.R;
import com.example.gym360.data.local.entity.StoreProductEntity;
import com.example.gym360.domain.model.StoreOrder;
import com.example.gym360.data.repository.StoreRepository;
import com.example.gym360.data.utils.ProductImageLoader;
import com.example.gym360.domain.model.StoreProduct;
import com.example.gym360.data.utils.StoreNetworkState;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.firebase.firestore.ListenerRegistration;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * El dministrador puede manejar las ordenes: pendientes, nueva presencial, historial y
 * transiciones auditables.
 */
public final class StoreOrdersFragment extends Fragment {
    private StoreRepository repo;
    private ListenerRegistration listener;
    private ListenerRegistration productsListener;
    private final List<StoreOrder> orders = new ArrayList<>();
    private final List<StoreProduct> products = new ArrayList<>();
    private StoreOrderAdapter adapter;
    private TextView info, empty, offline;
    private View newCounter;
    private int tab = 0;
    private MaterialButtonToggleGroup tabs;
    private View filtersPanel;
    private StoreOrderFilters filters;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle s) {
        return i.inflate(R.layout.fragment_store_orders, p, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle s) {
        repo = new StoreRepository(requireContext());
        info = v.findViewById(R.id.tvOrderSectionInfo);
        empty = v.findViewById(R.id.tvOrdersEmpty);
        offline = v.findViewById(R.id.tvOrdersOffline);
        newCounter = v.findViewById(R.id.btnNewCounterSale);
        RecyclerView list = v.findViewById(R.id.recyclerStoreOrders);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new StoreOrderAdapter(true, this::showDetails);
        list.setAdapter(adapter);
        tabs = v.findViewById(R.id.groupOrderTabs);
        filtersPanel = v.findViewById(R.id.llOrderFilters);
        filters = new StoreOrderFilters(this, v, repo, true, () -> {
            filter();
            list.scrollToPosition(0);
        });
        tabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) selectTab(checkedId == R.id.btnOrdersPending ? 0 : checkedId == R.id.btnOrdersCounter ? 1 : 2);
        });
        newCounter.setOnClickListener(w -> newCounterSale());
        productsListener = repo.listenProducts(true, new StoreRepository.CatalogCallback() {
            @Override
            public void onState(boolean cache, int pending) {
            }

            @Override
            public void onError(String error) {
            }
        });
        repo.observeProducts().observe(getViewLifecycleOwner(), rows -> {
            products.clear();
            if (rows != null)
                for (StoreProductEntity e : rows)
                    products.add(StoreProduct.fromLocal(e));
        });
        listener = repo.listenOrders(true, new StoreRepository.OrdersCallback() {
            @Override
            public void onOrders(List<StoreOrder> result, boolean cache) {
                if (!isAdded())
                    return;
                orders.clear();
                orders.addAll(result);
                filter();
                offline.setVisibility(cache && !StoreNetworkState.online(requireContext()) ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onError(String message) {
                if (isAdded()) {
                    offline.setVisibility(View.VISIBLE);
                    offline.setText("No se pueden actualizar pedidos. Mostrando copia local.");
                }
            }
        });
        selectTab(s == null ? 0 : s.getInt("storeOrdersTab", 0));
    }

    private void selectTab(int selected) {
        tab = selected;
        if (filters != null)
            filters.setSection(tab);
        int checked = tab == 0 ? R.id.btnOrdersPending : tab == 1 ? R.id.btnOrdersCounter : R.id.btnOrdersHistory;
        if (tabs.getCheckedButtonId() != checked) tabs.check(checked);
        filtersPanel.setVisibility(tab == 1 ? View.GONE : View.VISIBLE);
        newCounter.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        if (tab == 0)
            info.setText("Pedidos de la app pendientes de preparar o entregar");
        else if (tab == 1)
            info.setText(
                    "Registra ventas presenciales asociadas a un cliente. Las ventas completadas figuran en Historial.");
        else
            info.setText("Pedidos entregados, cancelados o reembolsados. Selecciona uno para consultar detalles.");
        filter();
    }

    private void filter() {
        if (adapter == null)
            return;
        List<StoreOrder> filtered = new ArrayList<>();
        for (StoreOrder o : orders) {
            if (tab == 0 && "APP".equals(o.source) && ("PENDING".equals(o.status) || "READY".equals(o.status)))
                filtered.add(o);
            if (tab == 2
                    && ("DELIVERED".equals(o.status) || "CANCELLED".equals(o.status) || "REFUNDED".equals(o.status)))
                filtered.add(o);
        }
        if (filters != null)
            filters.apply(filtered);
        adapter.submit(filtered);
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(tab == 1 ? "Usa el botón superior para registrar una venta presencial"
                : "No hay pedidos en esta sección.");
    }

    private void showDetails(StoreOrder o) {
        StringBuilder b = new StringBuilder();
        b.append("Pedido: ").append(o.id).append("\nCliente: ").append(o.userUid)
                .append("\nOrigen: ").append(o.source).append("\nEstado: ").append(o.status)
                .append("\nPago: ").append(o.paymentMethod)
                .append("\n\nDetalle:\n");
        for (String line : o.lines)
            b.append("• ").append(line).append("\n");
        b.append("\nTotal: ").append(StoreRepository.money(o.totalCents));
        if (o.deliveredAtMillis > 0)
            b.append("\nEntregado: ").append(DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM, DateFormat.SHORT, new Locale("es", "SV")).format(new Date(o.deliveredAtMillis)));
        if (!o.deliveryNote.isEmpty())
            b.append("\nNota de entrega: ").append(o.deliveryNote);
        String[] actions;
        if ("PENDING".equals(o.status))
            actions = new String[] { "Marcar preparado", "Cancelar y reembolsar" };
        else if ("READY".equals(o.status))
            actions = new String[] { "Marcar entregado", "Cancelar y reembolsar" };
        else if ("DELIVERED".equals(o.status))
            actions = new String[] { "Registrar reembolso" };
        else
            actions = new String[0];
        StoreUiDialog modal = new StoreUiDialog(this, "Detalles de pedido", actions.length > 0 ? "Acciones" : "Cerrar",
                actions.length > 0 ? "Cerrar" : null);
        modal.message(b.toString());
        if (actions.length > 0) modal.positive.setOnClickListener(v -> {
            modal.dialog.dismiss();
            StoreUiDialog choices = new StoreUiDialog(this, "Acciones del pedido", null, "Volver");
            for (int i = 0; i < actions.length; i++) {
                final int which = i;
                MaterialButton button = (MaterialButton) LayoutInflater.from(requireContext())
                        .inflate(R.layout.dialog_store_action_button, choices.body, false);
                button.setText(actions[i]);
                choices.add(button);
                button.setOnClickListener(w -> {
                    choices.dialog.dismiss();
                    if ("PENDING".equals(o.status)) transitionDialog(o, which == 0 ? "READY" : "CANCELLED");
                    else if ("READY".equals(o.status)) transitionDialog(o, which == 0 ? "DELIVERED" : "CANCELLED");
                    else transitionDialog(o, "REFUNDED");
                });
            }
            choices.negative.setOnClickListener(w -> { choices.dialog.dismiss(); showDetails(o); });
            choices.show();
        });
        modal.show();
    }

    private void transitionDialog(StoreOrder o, String action) {
        String title = "READY".equals(action) ? "Pedido preparado"
                : "DELIVERED".equals(action) ? "Confirmar entrega"
                : "CANCELLED".equals(action) ? "Cancelar pedido" : "Registrar reembolso";
        StoreUiDialog modal = new StoreUiDialog(this, title, "Confirmar", "Volver");
        View field = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_store_note, modal.body, false);
        EditText note = field.findViewById(R.id.etStoreModalNote);
        if ("READY".equals(action)) note.setText("Preparado en recepción");
        String warning = "REFUNDED".equals(action) && "CASH".equals(o.paymentMethod)
                ? "Importante: el reembolso en efectivo se registra, pero el dinero se devuelve físicamente en recepción. No se repone stock automáticamente.\n"
                : "REFUNDED".equals(action) ? "Se devuelve el saldo; no se repone stock automáticamente.\n"
                : "CANCELLED".equals(action)
                ? "Se devolverá el saldo prepago si corresponde y se repondrán existencias.\n"
                : "";
        if (!warning.isEmpty()) modal.message(warning);
        modal.add(field);
        String operationId = "evt_" + o.id + "_" + action;
        modal.negative.setOnClickListener(v -> { modal.dialog.dismiss(); showDetails(o); });
        modal.positive.setOnClickListener(v -> {
            String text = note.getText().toString().trim();
            if ((action.equals("CANCELLED") || action.equals("REFUNDED")) && text.length() < 3) {
                note.setError("Indica el motivo");
                return;
            }
            modal.positive.setEnabled(false);
            modal.negative.setEnabled(false);
            modal.dialog.setCancelable(false);
            note.setEnabled(false);
            repo.transition(o.id, action, text, operationId, new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (isAdded() && getView() != null && modal.dialog.isShowing()) {
                        modal.dialog.dismiss();
                        toast("Pedido actualizado: " + r.get("status"));
                    }
                }

                @Override
                public void onError(String err) {
                    if (isAdded() && getView() != null && modal.dialog.isShowing()) {
                        modal.positive.setEnabled(true);
                        modal.negative.setEnabled(true);
                        modal.dialog.setCancelable(true);
                        note.setEnabled(true);
                        toast(err);
                    }
                }
            });
        });
        modal.show();
    }

    private void newCounterSale() {
        StoreUiDialog modal = new StoreUiDialog(this, "Nueva venta presencial", "Registrar venta", "Cancelar");
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_store_counter_sale, modal.body, false);
        modal.add(form);
        EditText customer = form.findViewById(R.id.etCounterCustomer);
        TextView userInfo = form.findViewById(R.id.tvCounterCustomer);
        TextView total = form.findViewById(R.id.tvCounterTotal);
        LinearLayout lines = form.findViewById(R.id.llCounterProducts);
        MaterialAutoCompleteTextView payment = form.findViewById(R.id.spCounterPayment);
        final int[] paymentIndex = {0};
        payment.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item,
                new String[] { "Efectivo presencial", "Saldo prepago" }));
        payment.setText("Efectivo presencial", false);
        payment.setOnItemClickListener((parent, view, position, id) -> paymentIndex[0] = position);
        Map<String, Integer> selected = new LinkedHashMap<>();
        final String[] uid = { "" };
        final int[] searchRevision = {0};
        final boolean[] sending = {false};
        customer.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                searchRevision[0]++;
                uid[0] = "";
                userInfo.setText("Busca y confirma el cliente");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        form.findViewById(R.id.btnResolveCustomer).setOnClickListener(v -> {
            if (sending[0]) return;
            final int revision = ++searchRevision[0];
            uid[0] = "";
            userInfo.setText("Buscando cliente…");
            repo.resolveCustomer(customer.getText().toString().trim(), new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (!isAdded() || getView() == null || !modal.dialog.isShowing() || revision != searchRevision[0])
                        return;
                    Object resolved = r.get("uid");
                    if (!(resolved instanceof String) || ((String) resolved).isEmpty()) { onError("Cliente no confirmado"); return; }
                    uid[0] = (String) resolved;
                    userInfo.setText("Cliente: " + r.get("fullName") + " (" + r.get("email") + ")");
                }

                @Override
                public void onError(String e) {
                    if (!modal.dialog.isShowing() || revision != searchRevision[0]) return;
                    uid[0] = "";
                    userInfo.setText("Cliente no confirmado");
                    toast(e);
                }
            });
        });
        Runnable redraw = () -> {
            lines.removeAllViews();
            long amount = 0;
            for (Map.Entry<String, Integer> entry : selected.entrySet()) {
                StoreProduct p = findProduct(entry.getKey());
                if (p == null)
                    continue;
                amount += p.priceCents * entry.getValue();
                View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_store_counter_line, lines, false);
                ((TextView) row.findViewById(R.id.tvCounterLine)).setText(p.name + " ×" + entry.getValue() +
                        "\n" + StoreRepository.money(p.priceCents * entry.getValue()));
                row.findViewById(R.id.btnCounterLineRemove).setOnClickListener(v -> {
                    if (sending[0]) return;
                    selected.remove(p.id);
                    lines.removeView(row);
                    long recomputed = 0;
                    for (Map.Entry<String, Integer> remaining : selected.entrySet()) {
                        StoreProduct other = findProduct(remaining.getKey());
                        if (other != null)
                            recomputed += other.priceCents * remaining.getValue();
                    }
                    total.setText("Total estimado: " + StoreRepository.money(recomputed));
                });
                lines.addView(row);
            }
            total.setText("Total estimado: " + StoreRepository.money(amount));
        };
        form.findViewById(R.id.btnCounterAddProduct).setOnClickListener(v -> {
            if (sending[0]) return;
            List<StoreProduct> available = new ArrayList<>();
            for (StoreProduct p : products)
                if (p.active && p.stock > 0)
                    available.add(p);
            String[] names = new String[available.size()];
            for (int i = 0; i < available.size(); i++)
                names[i] = available.get(i).name + " · " + StoreRepository.money(available.get(i).priceCents)
                        + " · stock " + available.get(i).stock;
            if (available.isEmpty()) { toast("No hay productos con existencias disponibles"); return; }

            new MaterialAlertDialogBuilder(requireContext()).setTitle("Selecciona producto")
                    .setItems(names, (d, which) -> {
                        StoreProduct p = available.get(which);
                        StoreUiDialog quantityModal = new StoreUiDialog(this, "Cantidad de " + p.name, "Agregar", "Volver");
                        View field = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_store_quantity, quantityModal.body, false);
                        EditText quantity = field.findViewById(R.id.etStoreModalQuantity);
                        quantityModal.add(field);
                        quantityModal.positive.setOnClickListener(v2 -> {
                            try {
                                int q = Integer.parseInt(quantity.getText().toString());
                                if (q <= 0 || q + selected.getOrDefault(p.id, 0) > p.stock
                                        || q + selected.getOrDefault(p.id, 0) > 99) {
                                    quantity.setError("Cantidad mayor al stock o al máximo de 99"); return;
                                }
                                selected.put(p.id, selected.getOrDefault(p.id, 0) + q);
                                redraw.run(); quantityModal.dialog.dismiss();
                            } catch (NumberFormatException e) { quantity.setError("Cantidad no válida"); }
                        });
                        quantityModal.show();
                    }).show();
        });
        String operationId = StoreRepository.operationId();
        modal.positive.setOnClickListener(v -> {
            if (sending[0]) return;
            if (uid[0].isEmpty()) {
                toast("Selecciona y verifica al cliente por correo o UID");
                return;
            }
            if (selected.isEmpty()) {
                toast("Agrega al menos un producto");
                return;
            }
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map.Entry<String, Integer> e : selected.entrySet()) {
                Map<String, Object> line = new HashMap<>();
                line.put("productId", e.getKey());
                line.put("quantity", e.getValue());
                items.add(line);
            }
            sending[0] = true;
            modal.positive.setEnabled(false);
            modal.negative.setEnabled(false);
            modal.dialog.setCancelable(false);
            customer.setEnabled(false); payment.setEnabled(false);
            form.findViewById(R.id.btnResolveCustomer).setEnabled(false);
            form.findViewById(R.id.btnCounterAddProduct).setEnabled(false);
            String method = paymentIndex[0] == 0 ? "CASH" : "WALLET";
            repo.counterSale(uid[0], method, items, operationId, new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (isAdded() && getView() != null && modal.dialog.isShowing()) {
                        modal.dialog.dismiss();
                        toast("Venta registrada: " + r.get("orderId"));
                        selectTab(2);
                    }
                }

                @Override
                public void onError(String error) {
                    if (isAdded() && getView() != null && modal.dialog.isShowing()) {
                        sending[0] = false;
                        modal.positive.setEnabled(true); modal.negative.setEnabled(true);
                        modal.dialog.setCancelable(true);
                        customer.setEnabled(true); payment.setEnabled(true);
                        form.findViewById(R.id.btnResolveCustomer).setEnabled(true);
                        form.findViewById(R.id.btnCounterAddProduct).setEnabled(true);
                        toast("No confirmada: " + error);
                    }
                }
            });
        });
        modal.show();
    }

    private StoreProduct findProduct(String id) {
        for (StoreProduct p : products)
            if (p.id.equals(id))
                return p;
        return null;
    }

    private void toast(String msg) {
        if (isAdded())
            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("storeOrdersTab", tab);
    }

    @Override
    public void onDestroyView() {
        if (listener != null) {
            listener.remove();
            listener = null;
        }
        if (productsListener != null) {
            productsListener.remove();
            productsListener = null;
        }
        super.onDestroyView();
    }
}
