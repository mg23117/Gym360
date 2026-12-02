package com.example.gym360.feature.store;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.R;
import com.example.gym360.domain.model.StoreOrder;
import com.example.gym360.data.repository.StoreRepository;
import com.google.android.material.button.MaterialButton;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class StoreOrderAdapter extends RecyclerView.Adapter<StoreOrderAdapter.Holder> {
    public interface Click {
        void select(StoreOrder order);
    }

    private final Click click;
    private final boolean admin;
    private List<StoreOrder> data = new ArrayList<>();

    public StoreOrderAdapter(boolean admin, Click click) {
        this.admin = admin;
        this.click = click;
    }

    public void submit(List<StoreOrder> items) {
        data = new ArrayList<>(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_store_order, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        StoreOrder o = data.get(pos);
        String shortId = o.id.length() > 8 ? o.id.substring(o.id.length() - 8) : o.id;
        h.title.setText(("APP".equals(o.source) ? "Pedido #" : "Venta #") + shortId);
        h.total.setText(StoreRepository.money(o.totalCents));
        h.info.setText(("APP".equals(o.source) ? "Compra desde app" : "Venta presencial") + " · " +
                ("CASH".equals(o.paymentMethod) ? "Efectivo" : "WALLET".equals(o.paymentMethod) ? "Saldo prepago" : o.paymentMethod) +
                "\n" + (o.createdAtMillis > 0 ? formatDate(o.createdAtMillis) : "Fecha no disponible") +
                (admin ? "\nCliente: " + o.userUid : ""));
        h.button.setText(admin ? "Ver detalles y acciones" : "Ver detalles");
        String label = "PENDING".equals(o.status) ? "Pendiente de preparación"
                : "READY".equals(o.status) ? "Listo para retirar"
                : "DELIVERED".equals(o.status) ? "Entregado"
                : "CANCELLED".equals(o.status) ? "Cancelado"
                : "REFUNDED".equals(o.status) ? "Reembolsado" : o.status;
        h.status.setText("Estado: " + label);
        h.itemView.setOnClickListener(v -> click.select(o));
        h.button.setOnClickListener(v -> click.select(o));
    }

    private static String formatDate(long millis) {
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, new Locale("es", "SV"));
        format.setTimeZone(java.util.TimeZone.getTimeZone("America/El_Salvador"));
        return format.format(new Date(millis));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title, info, status, total;
        final MaterialButton button;

        Holder(View v) {
            super(v);
            title = v.findViewById(R.id.tvOrderCardTitle);
            total = v.findViewById(R.id.tvOrderCardTotal);
            info = v.findViewById(R.id.tvOrderCardInfo);
            status = v.findViewById(R.id.tvOrderCardStatus);
            button = v.findViewById(R.id.btnOrderDetails);
        }
    }
}
