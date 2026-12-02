package com.example.gym360.feature.store;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.HomeActivity;
import com.example.gym360.R;
import com.example.gym360.data.repository.ClientAccountRepository;
import com.example.gym360.data.local.entity.StoreCartItemEntity;
import com.example.gym360.data.local.entity.StoreProductEntity;
import com.example.gym360.data.utils.ProductImageLoader;
import com.example.gym360.domain.model.StoreProduct;
import com.example.gym360.data.repository.StoreRepository;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * El carrito no hace cobros offline. Pero si mantiene el ID del intento incierto para evitar doble cargo.
 */
public final class StoreCartFragment extends Fragment {
    private com.google.firebase.firestore.ListenerRegistration cartListener;
    private com.google.firebase.firestore.ListenerRegistration productsListener;
    private StoreRepository repo;
    private ClientAccountRepository account;
    private String uid;
    private List<StoreCartItemEntity> cart = new ArrayList<>();
    private final Map<String, StoreProduct> products = new HashMap<>();
    private RecyclerView list;
    private TextView total, balance, hint;
    private com.google.android.material.button.MaterialButton checkout;
    private long balanceCents = -1;
    private SharedPreferences pending;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_store_cart, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        uid = StoreRepository.currentUid();
        repo = new StoreRepository(requireContext());
        account = new ClientAccountRepository(requireContext());
        pending = requireContext().getSharedPreferences("Gym360PendingStoreOrders", Context.MODE_PRIVATE);
        list = view.findViewById(R.id.recyclerStoreCart);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        total = view.findViewById(R.id.tvStoreCartTotal);
        balance = view.findViewById(R.id.tvStoreCartBalance);
        hint = view.findViewById(R.id.tvStoreCartHint);
        checkout = view.findViewById(R.id.btnStoreCheckout);
        view.findViewById(R.id.btnStoreCartBack).setOnClickListener(v -> backToStore());
        cartListener = repo.listenCart(uid);
        productsListener = repo.listenProducts(false, new StoreRepository.CatalogCallback() {
            @Override
            public void onState(boolean cache, int count) {
            }

            @Override
            public void onError(String error) {
            }
        });
        repo.observeProducts().observe(getViewLifecycleOwner(), rows -> {
            products.clear();
            if (rows != null)
                for (StoreProductEntity e : rows)
                    products.put(e.id, StoreProduct.fromLocal(e));
            render();
        });
        repo.observeCart(uid).observe(getViewLifecycleOwner(), rows -> {
            cart = rows == null ? new ArrayList<>() : new ArrayList<>(rows);
            render();
        });
        account.observeWallet(uid).observe(getViewLifecycleOwner(), wallet -> {
            balanceCents = wallet == null ? -1 : wallet.balanceCents;
            balance.setText(balanceCents < 0 ? "Saldo: sin datos recientes"
                    : "Saldo conocido: " + StoreRepository.money(balanceCents));
        });
        account.refreshFromServer(null);
        checkout.setOnClickListener(v -> confirmPurchase());
        checkPreviousAttempt();
    }

    private String pendingKey() {
        return "pending_" + uid;
    }

    private String currentPending() {
        return pending.getString(pendingKey(), "");
    }

    private String signature() {
        StringBuilder b = new StringBuilder();
        for (StoreCartItemEntity item : cart)
            b.append(item.productId).append(':').append(item.quantity).append(';');
        return b.toString();
    }

    private boolean cartLocked() {
        if (currentPending().isEmpty())
            return false;
        toast("Hay un pago sin confirmar. Reintenta o consulta su resultado antes de cambiar el carrito.");
        return true;
    }

    private void render() {
        if (list == null)
            return;
        long sum = 0;
        for (StoreCartItemEntity item : cart) {
            StoreProduct p = products.get(item.productId);
            if (p != null)
                sum += p.priceCents * item.quantity;
        }
        total.setText("Total estimado: " + StoreRepository.money(sum));
        final long amount = sum;
        checkout.setEnabled(!cart.isEmpty());
        if (!currentPending().isEmpty())
            hint.setText("Compra pendiente de confirmar. Utiliza el mismo intento para evitar cargos duplicados.");
        else
            hint.setText("Los precios, el saldo y el stock se validarán nuevamente en el servidor.");
        list.setAdapter(new CartAdapter());
    }

    private final class CartAdapter extends RecyclerView.Adapter<CartAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup p, int t) {
            return new Holder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_store_cart, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            StoreCartItemEntity item = cart.get(position);
            StoreProduct p = products.get(item.productId);
            h.name.setText(p == null ? "Producto no disponible" : p.name);
            h.price.setText(p == null ? "Precio no disponible" : StoreRepository.money(p.priceCents));
            h.qty.setText(String.valueOf(item.quantity));
            ProductImageLoader.show(h.image, p == null ? "" : p.mainImage());
            h.plus.setOnClickListener(v -> {
                if (!cartLocked() && item.quantity < 99)
                    repo.addToCart(uid, item.productId, 1);
            });
            h.minus.setOnClickListener(v -> {
                if (!cartLocked())
                    repo.addToCart(uid, item.productId, -1);
            });
            h.remove.setOnClickListener(v -> {
                if (!cartLocked())
                    repo.removeFromCart(uid, item.productId);
            });
        }

        @Override
        public int getItemCount() {
            return cart.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView name, price, qty;
            final ImageView image;
            final View plus, minus, remove;

            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.tvCartItemName);
                price = v.findViewById(R.id.tvCartItemPrice);
                qty = v.findViewById(R.id.tvCartItemQty);
                image = v.findViewById(R.id.imgCartItem);
                plus = v.findViewById(R.id.btnCartPlus);
                minus = v.findViewById(R.id.btnCartMinus);
                remove = v.findViewById(R.id.btnCartRemove);
            }
        }
    }

    private void confirmPurchase() {
        if (cart.isEmpty()) {
            toast("El carrito está vacío");
            return;
        }
        long amount = 0;
        for (StoreCartItemEntity item : cart) {
            StoreProduct p = products.get(item.productId);
            if (p == null || !p.active) {
                toast("Hay productos no disponibles. Corrige el carrito.");
                return;
            }
            amount += p.priceCents * item.quantity;
        }
        long after = balanceCents < 0 ? -1 : balanceCents - amount;
        String message = "Productos: " + cart.size() + " tipo(s)\n\nTotal estimado: " + StoreRepository.money(amount)
                + "\n" +
                "Saldo conocido: " + (balanceCents < 0 ? "No disponible" : StoreRepository.money(balanceCents)) + "\n" +
                "Saldo estimado después: " + (after < 0 ? "Por verificar" : StoreRepository.money(after)) + "\n\n" +
                "El servidor verificará existencias y saldo antes de cobrar. Retiro en recepción.";
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Confirmar pedido")
                .setMessage(message).setNegativeButton("Cancelar", null)
                .setPositiveButton("Confirmar compra", (d, w) -> submitOrder()).show();
    }

    private void submitOrder() {
        String current = currentPending();
        String signature = signature();
        String previousSignature = pending.getString("signature_" + uid, "");
        if (!current.isEmpty() && !previousSignature.equals(signature)) {
            toast("El carrito cambió tras un pago incierto. Verifica la compra anterior antes de continuar.");
            return;
        }
        String id = current.isEmpty() ? StoreRepository.operationId() : current;
        pending.edit().putString(pendingKey(), id).putString("signature_" + uid, signature).apply();
        checkout.setEnabled(false);
        repo.checkout(StoreRepository.toServerItems(cart), id, new StoreRepository.ReceiptCallback() {
            @Override
            public void onSuccess(Map<String, Object> result) {
                if (!isAdded())
                    return;
                pending.edit().remove(pendingKey()).remove("signature_" + uid).apply();
                repo.clearCart(uid);
                account.refreshFromServer(null);
                Object total = result.get("totalCents");
                String message = "Pedido confirmado: " + result.get("orderId") + "\n\n" +
                        "Total: "
                        + (total instanceof Number ? StoreRepository.money(((Number) total).longValue())
                        : "Consulta tu historial")
                        + "\n" +
                        "Estado: " + result.get("status") + "\n\nRetíralo en la recepción cuando esté listo.";
                new MaterialAlertDialogBuilder(requireContext()).setTitle("¡Compra realizada!")
                        .setMessage(message).setPositiveButton("Aceptar", (d, w) -> backToStore()).show();
            }

            @Override
            public void onError(String error) {
                if (!isAdded())
                    return;
                checkout.setEnabled(true);
                // Errores confirmados del negocio no realizan cobros. Desbloquear el carrito.
                if (error.contains("insuficiente") || error.contains("no disponible") || error.contains("inválid")
                        || error.contains("Stock") || error.contains("no existe") || error.contains("agotado")) {
                    pending.edit().remove(pendingKey()).remove("signature_" + uid).apply();
                }
                toast("Compra sin confirmar: " + error + ". Si hay duda, reintenta con el mismo pedido.");
            }
        });
    }

    private void checkPreviousAttempt() {
        String id = currentPending();
        if (id.isEmpty())
            return;
        FirebaseFirestore.getInstance().collection("orders").document(id).get(Source.SERVER)
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || !doc.exists())
                        return;
                    if (!uid.equals(doc.getString("userUid")))
                        return;
                    pending.edit().remove(pendingKey()).remove("signature_" + uid).apply();
                    repo.clearCart(uid);
                    account.refreshFromServer(null);
                    toast("El pedido anterior ya fue registrado. Puedes consultarlo en el historial.");
                });
    }

    private void backToStore() {
        if (getActivity() instanceof HomeActivity)
            ((HomeActivity) getActivity()).openStore();
    }

    private void toast(String msg) {
        if (isAdded())
            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onDestroyView() {
        if (cartListener != null) {
            cartListener.remove();
            cartListener = null;
        }
        if (productsListener != null) {
            productsListener.remove();
            productsListener = null;
        }
        super.onDestroyView();
    }
}
