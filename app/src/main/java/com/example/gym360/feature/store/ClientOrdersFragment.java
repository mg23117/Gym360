package com.example.gym360.feature.store;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.R;
import com.example.gym360.domain.model.StoreOrder;
import com.example.gym360.data.repository.StoreRepository;
import com.example.gym360.data.utils.StoreNetworkState;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * Vista de cliente: para que pueda revisar sus pedidos, sin modificar estados ni
 * los cobros.
 */
public final class ClientOrdersFragment extends Fragment {
    private ListenerRegistration subscription;
    private final List<StoreOrder> orders = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle s) {
        return i.inflate(R.layout.fragment_store_orders, p, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        view.findViewById(R.id.scrollOrderTabs).setVisibility(View.GONE);
        view.findViewById(R.id.btnNewCounterSale).setVisibility(View.GONE);
        ((android.widget.TextView) view.findViewById(R.id.tvStoreOrdersTitle)).setText("Mis pedidos");
        ((android.widget.TextView) view.findViewById(R.id.tvOrderSectionInfo))
                .setText("Consulta el estado y la entrega de tus compras.");
        RecyclerView recycler = view.findViewById(R.id.recyclerStoreOrders);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        StoreOrderAdapter adapter = new StoreOrderAdapter(false, order -> {
            StringBuilder details = new StringBuilder(
                    "ID: " + order.id + "\nEstado: " + order.status + "\n\nProductos:\n");
            for (String line : order.lines)
                details.append("• ").append(line).append('\n');
            details.append("\nTotal: ").append(StoreRepository.money(order.totalCents));
            details.append("\n");
            if ("READY".equals(order.status))
                details.append("Tu pedido está listo para ser retirado en recepción.");
            else if ("PENDING".equals(order.status))
                details.append("Estamos preparando tu pedido.");
            else if ("DELIVERED".equals(order.status))
                details.append("Pedido entregado.");
            else if ("REFUNDED".equals(order.status))
                details.append("Pedido reembolsado.");
            else if ("CANCELLED".equals(order.status))
                details.append("Pedido cancelado.");
            StoreUiDialog.message(this, "Detalle del pedido", details.toString());
        });
        recycler.setAdapter(adapter);
        StoreRepository repo = new StoreRepository(requireContext());
        final StoreOrderFilters[] filters = new StoreOrderFilters[1];
        Runnable render = () -> {
            List<StoreOrder> filtered = new ArrayList<>(orders);
            filters[0].apply(filtered);
            adapter.submit(filtered);
            view.findViewById(R.id.tvOrdersEmpty).setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        };
        filters[0] = new StoreOrderFilters(this, view, repo, false, () -> { render.run(); recycler.scrollToPosition(0); });
        subscription = repo.listenOrders(false, new StoreRepository.OrdersCallback() {
            @Override
            public void onOrders(List<StoreOrder> rows, boolean offline) {
                if (!isAdded() || getView() != view)
                    return;
                orders.clear();
                orders.addAll(rows);
                render.run();
                view.findViewById(R.id.tvOrdersOffline).setVisibility(
                        offline && !StoreNetworkState.online(requireContext()) ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onError(String e) {
                if (isAdded() && getView() == view)
                    view.findViewById(R.id.tvOrdersOffline).setVisibility(View.VISIBLE);
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (subscription != null) {
            subscription.remove();
            subscription = null;
        }
        super.onDestroyView();
    }
}
