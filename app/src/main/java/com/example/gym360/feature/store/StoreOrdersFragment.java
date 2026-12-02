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
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
        adapter = new StoreOrderAdapter(this::showDetails);
        list.setAdapter(adapter);
        v.findViewById(R.id.btnOrdersPending).setOnClickListener(w -> selectTab(0));
        v.findViewById(R.id.btnOrdersCounter).setOnClickListener(w -> selectTab(1));
        v.findViewById(R.id.btnOrdersHistory).setOnClickListener(w -> selectTab(2));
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
        selectTab(0);
    }

    private void selectTab(int selected) {
        tab = selected;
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
            if (tab == 2 && !("PENDING".equals(o.status) || "READY".equals(o.status)))
                filtered.add(o);
        }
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
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext());
        builder.setTitle("Detalles de pedido").setMessage(b.toString()).setPositiveButton("Cerrar", null);
        if (actions.length > 0)
            builder.setNeutralButton("Acciones", (d, w) -> {
                new MaterialAlertDialogBuilder(requireContext()).setTitle("¿Qué deseas hacer?")
                        .setItems(actions, (d2, which) -> {
                            if ("PENDING".equals(o.status))
                                transitionDialog(o, which == 0 ? "READY" : "CANCELLED");
                            else if ("READY".equals(o.status))
                                transitionDialog(o, which == 0 ? "DELIVERED" : "CANCELLED");
                            else
                                transitionDialog(o, "REFUNDED");
                        }).setNegativeButton("Volver", null).show();
            });
        builder.show();
    }

    private void transitionDialog(StoreOrder o, String action) {
        String title = "READY".equals(action) ? "Pedido preparado"
                : "DELIVERED".equals(action) ? "Confirmar entrega"
                : "CANCELLED".equals(action) ? "Cancelar pedido" : "Registrar reembolso";
        EditText note = new EditText(requireContext());
        note.setHint("Nota o motivo");
        note.setMinLines(2);
        if ("READY".equals(action))
            note.setText("Preparado en recepción");
        String warning = "REFUNDED".equals(action) && "CASH".equals(o.paymentMethod)
                ? "Importante: el reembolso en efectivo se registra, pero el dinero se devuelve físicamente en recepción. No se repone stock automáticamente.\n"
                : "REFUNDED".equals(action) ? "Se devuelve el saldo; no se repone stock automáticamente.\n"
                : "CANCELLED".equals(action)
                ? "Se devolverá el saldo prepago si corresponde y se repondrán existencias.\n"
                : "";
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(22, 6, 22, 6);
        TextView w = new TextView(requireContext());
        w.setText(warning);
        container.addView(w);
        container.addView(note);
        String operationId = "evt_" + o.id + "_" + action;
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext()).setTitle(title)
                .setView(container).setNegativeButton("Volver", null).setPositiveButton("Confirmar", null).create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = note.getText().toString().trim();
            if ((action.equals("CANCELLED") || action.equals("REFUNDED")) && text.length() < 3) {
                note.setError("Indica el motivo");
                return;
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            repo.transition(o.id, action, text, operationId, new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (isAdded()) {
                        dialog.dismiss();
                        toast("Pedido actualizado: " + r.get("status"));
                    }
                }

                @Override
                public void onError(String err) {
                    if (isAdded()) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        toast(err);
                    }
                }
            });
        }));
        dialog.show();
    }

    private void newCounterSale() {
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_store_counter_sale, null);
        EditText customer = form.findViewById(R.id.etCounterCustomer);
        TextView userInfo = form.findViewById(R.id.tvCounterCustomer);
        TextView total = form.findViewById(R.id.tvCounterTotal);
        LinearLayout lines = form.findViewById(R.id.llCounterProducts);
        Spinner payment = form.findViewById(R.id.spCounterPayment);
        payment.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item,
                new String[] { "Efectivo presencial", "Saldo prepago" }));
        Map<String, Integer> selected = new LinkedHashMap<>();
        final String[] uid = { "" };
        customer.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                uid[0] = "";
                userInfo.setText("Busca y confirma el cliente");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        form.findViewById(R.id.btnResolveCustomer).setOnClickListener(v -> {
            repo.resolveCustomer(customer.getText().toString().trim(), new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (!isAdded())
                        return;
                    uid[0] = String.valueOf(r.get("uid"));
                    userInfo.setText("Cliente: " + r.get("fullName") + " (" + r.get("email") + ")");
                }

                @Override
                public void onError(String e) {
                    uid[0] = "";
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
                TextView row = new TextView(requireContext());
                row.setText(p.name + " ×" + entry.getValue() +
                        " · " + StoreRepository.money(p.priceCents * entry.getValue()) + "   (tocar para eliminar)");
                row.setPadding(4, 14, 4, 14);
                row.setOnClickListener(v -> {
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
            List<StoreProduct> available = new ArrayList<>();
            for (StoreProduct p : products)
                if (p.active && p.stock > 0)
                    available.add(p);
            String[] names = new String[available.size()];
            for (int i = 0; i < available.size(); i++)
                names[i] = available.get(i).name + " · " + StoreRepository.money(available.get(i).priceCents)
                        + " · stock " + available.get(i).stock;
            new MaterialAlertDialogBuilder(requireContext()).setTitle("Selecciona producto")
                    .setItems(names, (d, which) -> {
                        StoreProduct p = available.get(which);
                        EditText quantity = new EditText(requireContext());
                        quantity.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                        quantity.setText("1");
                        quantity.setHint("Cantidad");
                        new MaterialAlertDialogBuilder(requireContext()).setTitle("Cantidad de " + p.name)
                                .setView(quantity).setNegativeButton("Volver", null)
                                .setPositiveButton("Agregar", (d2, w) -> {
                                    try {
                                        int q = Integer.parseInt(quantity.getText().toString());
                                        if (q <= 0 || q + selected.getOrDefault(p.id, 0) > p.stock
                                                || q + selected.getOrDefault(p.id, 0) > 99) {
                                            toast("Cantidad mayor al stock o al máximo de 99");
                                            return;
                                        }
                                        selected.put(p.id, selected.getOrDefault(p.id, 0) + q);
                                        redraw.run();
                                    } catch (Exception e) {
                                        toast("Cantidad no válida");
                                    }
                                }).show();
                    }).show();
        });
        String operationId = StoreRepository.operationId();
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext()).setTitle("Nueva venta presencial")
                .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Registrar venta", null).create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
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
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            String method = payment.getSelectedItemPosition() == 0 ? "CASH" : "WALLET";
            repo.counterSale(uid[0], method, items, operationId, new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> r) {
                    if (isAdded()) {
                        dialog.dismiss();
                        toast("Venta registrada: " + r.get("orderId"));
                        selectTab(2);
                    }
                }

                @Override
                public void onError(String error) {
                    if (isAdded()) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        toast("No confirmada: " + error);
                    }
                }
            });
        }));
        dialog.show();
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
