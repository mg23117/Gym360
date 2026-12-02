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
import java.util.List;

/**
 * Vista de cliente: para que pueda revisar sus pedidos, sin modificar estados ni
 * los cobros.
 */
public final class ClientOrdersFragment extends Fragment {
    private ListenerRegistration subscription;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle s) {
        return i.inflate(R.layout.fragment_store_orders, p, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        view.findViewById(R.id.btnOrdersPending).setVisibility(View.GONE);
        view.findViewById(R.id.btnOrdersCounter).setVisibility(View.GONE);
        view.findViewById(R.id.btnOrdersHistory).setVisibility(View.GONE);
        view.findViewById(R.id.btnNewCounterSale).setVisibility(View.GONE);
        ((android.widget.TextView) view.findViewById(R.id.tvOrderSectionInfo))
                .setText("Consulta el estado y la entrega de tus compras.");
        RecyclerView recycler = view.findViewById(R.id.recyclerStoreOrders);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        StoreOrderAdapter adapter = new StoreOrderAdapter(order -> {
            StringBuilder details = new StringBuilder(
                    "ID: " + order.id + "\nEstado: " + order.status + "\n\nProductos:\n");
            for (String line : order.lines)
                details.append("• ").append(line).append('\n');
            details.append("\nTotal: ").append(StoreRepository.money(order.totalCents));
            details.append("\n");
            if ("READY".equals(order.status))
                details.append("Tu pedido está listo para retirar en recepción.");
            else if ("PENDING".equals(order.status))
                details.append("Estamos preparando tu pedido.");
            else if ("DELIVERED".equals(order.status))
                details.append("Pedido entregado.");
            else if ("REFUNDED".equals(order.status))
                details.append("Pedido reembolsado.");
            else if ("CANCELLED".equals(order.status))
                details.append("Pedido cancelado.");
            new MaterialAlertDialogBuilder(requireContext()).setTitle("Detalle del pedido")
                    .setMessage(details.toString()).setPositiveButton("Cerrar", null).show();
        });
        recycler.setAdapter(adapter);
        subscription = new StoreRepository(requireContext()).listenOrders(false, new StoreRepository.OrdersCallback() {
            @Override
            public void onOrders(List<StoreOrder> rows, boolean offline) {
                if (!isAdded())
                    return;
                adapter.submit(rows);
                view.findViewById(R.id.tvOrdersEmpty).setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                view.findViewById(R.id.tvOrdersOffline).setVisibility(
                        offline && !StoreNetworkState.online(requireContext()) ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onError(String e) {
                if (isAdded())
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
