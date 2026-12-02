package com.example.gym360.feature.store;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.R;
import com.example.gym360.data.utils.ProductImageLoader;
import com.example.gym360.domain.model.StoreProduct;
import com.example.gym360.data.repository.StoreRepository;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.List;

public final class StoreProductAdapter extends RecyclerView.Adapter<StoreProductAdapter.Holder> {
    public interface Listener {
        void detail(StoreProduct item);

        void action(StoreProduct item);

        default void more(StoreProduct item, View anchor) { action(item); }
    }

    private final boolean admin;
    private final Listener listener;
    private List<StoreProduct> products = new ArrayList<>();

    public StoreProductAdapter(boolean admin, Listener listener) {
        this.admin = admin;
        this.listener = listener;
    }

    public void submit(List<StoreProduct> items) {
        products = new ArrayList<>(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(admin ? R.layout.item_store_product_admin : R.layout.item_store_product, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        StoreProduct p = products.get(pos);
        h.name.setText(p.name);
        h.price.setText(StoreRepository.money(p.priceCents));
        h.stock.setText("Stock: " + p.stock + (p.active ? "" : " · Desactivado"));
        ProductImageLoader.show(h.image, p.mainImage());
        h.itemView.setOnClickListener(v -> listener.detail(p));
        if (admin) {
            h.stock.setText("Stock: " + p.stock + (!p.active ? " · Inactivo" : p.stock == 0 ? " · Agotado" : ""));
            h.detail.setOnClickListener(v -> listener.detail(p));
            h.edit.setOnClickListener(v -> listener.action(p));
            h.more.setOnClickListener(v -> listener.more(p, v));
        } else {
            h.action.setEnabled(p.active && p.stock > 0);
            h.action.setOnClickListener(v -> listener.action(p));
        }
    }

    @Override
    public int getItemCount() {

        return products.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        ImageView image;
        TextView name, price, stock;
        MaterialButton action;
        View detail, edit, more;

        Holder(View v) {
            super(v);
            image = v.findViewById(R.id.imgStoreProduct);
            name = v.findViewById(R.id.tvStoreProductName);
            price = v.findViewById(R.id.tvStoreProductPrice);
            stock = v.findViewById(R.id.tvStoreProductStock);
            action = v.findViewById(R.id.btnStoreProductAction);
            detail = v.findViewById(R.id.btnStoreAdminDetail);
            edit = v.findViewById(R.id.btnStoreAdminEdit);
            more = v.findViewById(R.id.btnStoreAdminMore);
        }
    }
}

