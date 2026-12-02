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
    private List<StoreOrder> data = new ArrayList<>();

    public StoreOrderAdapter(Click click) {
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
        h.title.setText("Pedido " + o.id);
        h.info.setText(("APP".equals(o.source) ? "Pedido de app" : "Venta presencial") + " · " +
                StoreRepository.money(o.totalCents) + "\nCliente: " + o.userUid + "\n" +
                (o.createdAtMillis > 0 ? DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT,
                        new Locale("es", "SV")).format(new Date(o.createdAtMillis)) : "Fecha no disponible"));
        String label = "PENDING".equals(o.status) ? "Pendiente de preparación"
                : "READY".equals(o.status) ? "Listo para retirar"
                : "DELIVERED".equals(o.status) ? "Entregado"
                : "CANCELLED".equals(o.status) ? "Cancelado"
                : "REFUNDED".equals(o.status) ? "Reembolsado" : o.status;
        h.status.setText("Estado: " + label);
        h.itemView.setOnClickListener(v -> click.select(o));
        h.button.setOnClickListener(v -> click.select(o));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title, info, status;
        final View button;

        Holder(View v) {
            super(v);
            title = v.findViewById(R.id.tvOrderCardTitle);
            info = v.findViewById(R.id.tvOrderCardInfo);
            status = v.findViewById(R.id.tvOrderCardStatus);
            button = v.findViewById(R.id.btnOrderDetails);
        }
    }
}
