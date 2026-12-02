package com.example.gym360.feature.store;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import com.example.gym360.R;
import com.example.gym360.data.repository.StoreRepository;
import com.example.gym360.data.sync.StoreSyncNotifier;
import com.example.gym360.data.utils.ProductImageLoader;
import com.example.gym360.data.utils.StoreImageUploader;
import com.example.gym360.data.utils.StoreNetworkState;
import com.example.gym360.domain.model.StoreProduct;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Editor exclusivo del inventario. El repositorio conserva las escrituras
 * protegidas.
 */
final class StoreProductEditor {
    private static final String REASON = "Ajuste desde formulario de inventario";
    private final Fragment host;
    private final Context app;
    private final StoreRepository repo;
    private final StoreProduct existing;
    private final String uid, productId, key;
    private final SharedPreferences pending;
    private final Supplier<StoreProduct> latest;
    private final Runnable picker;
    private final List<String> photos = new ArrayList<>();
    private final boolean create;
    private final long baseline;
    private AlertDialog dialog;
    private View form;
    private EditText name, description, price, stock;
    private MaterialAutoCompleteTextView category;
    private MaterialSwitch active;
    private MaterialButton save, cancel, pick;
    private TextView imageState, result;
    private boolean busy, stockOnly, metadataSaved;

    StoreProductEditor(Fragment host, StoreRepository repo, StoreProduct existing,
                       Supplier<StoreProduct> latest, Runnable picker) {
        this.host = host;
        this.app = host.requireContext().getApplicationContext();
        this.repo = repo;
        this.existing = existing;
        this.latest = latest;
        this.picker = picker;
        create = existing == null;
        uid = StoreRepository.currentUid();
        productId = create ? UUID.randomUUID().toString() : existing.id;
        baseline = create ? 0 : existing.stock;
        key = uid + "|" + productId;
        pending = app.getSharedPreferences("Gym360PendingInventoryAdjustments", Context.MODE_PRIVATE);
        if (!create)
            photos.addAll(existing.imageUrls);
    }

    boolean isOpen() {
        return dialog != null && dialog.isShowing();
    }

    void dismiss() {
        if (isOpen())
            dialog.dismiss();
    }

    private boolean sameSession() {
        return !uid.isEmpty() && uid.equals(StoreRepository.currentUid());
    }

    private boolean visible() {
        return isOpen() && host.isAdded() && host.getView() != null && sameSession();
    }

    private void toast(String text) {
        if (sameSession())
            Toast.makeText(app, text, Toast.LENGTH_LONG).show();
    }

    void show() {
        form = LayoutInflater.from(host.requireContext()).inflate(R.layout.dialog_store_product_editor, null);
        ((TextView) form.findViewById(R.id.tvStoreEditorTitle)).setText(create ? "Crear producto" : "Editar producto");
        name = form.findViewById(R.id.etStoreEditorName);
        description = form.findViewById(R.id.etStoreEditorDescription);
        price = form.findViewById(R.id.etStoreEditorPrice);
        stock = form.findViewById(R.id.etStoreEditorStock);
        category = form.findViewById(R.id.spStoreEditorCategory);
        active = form.findViewById(R.id.swStoreEditorActive);
        save = form.findViewById(R.id.btnStoreEditorSave);
        cancel = form.findViewById(R.id.btnStoreEditorCancel);
        pick = form.findViewById(R.id.btnStorePickPhoto);
        result = form.findViewById(R.id.tvStoreEditorResult);
        imageState = form.findViewById(R.id.tvStoreUploadState);
        String[] options = Arrays.copyOfRange(StoreRepository.CATEGORIES, 1, StoreRepository.CATEGORIES.length);
        category.setAdapter(
                new ArrayAdapter<>(host.requireContext(), android.R.layout.simple_dropdown_item_1line, options));
        category.setKeyListener(null);
        category.setText(create ? options[0] : existing.category, false);
        active.setChecked(create || existing.active);
        stock.setText(Long.toString(baseline));
        if (!create) {
            name.setText(existing.name);
            description.setText(existing.description);
            price.setText(String.format(Locale.US, "%.2f", existing.priceCents / 100.0));
        }
        ((TextView) form.findViewById(R.id.tvStoreEditorStockLabel))
                .setText(create ? "Existencias iniciales" : "Cantidad disponible");
        ((TextView) form.findViewById(R.id.tvStoreEditorStockHelp)).setText(create
                ? "El stock inicial se registra por el servidor. Requiere Internet."
                : "Stock al abrir: " + baseline
                + ". Se aplicará la diferencia como ajuste auditado; las ventas simultáneas pueden cambiar el resultado.");
        form.findViewById(R.id.btnStoreStockMinus).setOnClickListener(v -> step(-1));
        form.findViewById(R.id.btnStoreStockPlus).setOnClickListener(v -> step(1));
        pick.setOnClickListener(v -> {
            if (busy || photos.size() >= 5)
                return;
            if (!StoreNetworkState.online(app)) {
                imageState.setText("Necesitas Internet para subir una fotografía.");
                return;
            }
            picker.run();
        });
        save.setText(create ? "Crear" : "Guardar");
        save.setOnClickListener(v -> submit());
        cancel.setOnClickListener(v -> dismiss());
        dialog = new MaterialAlertDialogBuilder(host.requireContext()).setView(form).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        renderPhotos();
        if (pending.contains(key + ".id"))
            recoverMode();
    }

    private void step(int delta) {
        if (busy || stockOnly)
            return;
        long value;
        try {
            value = Long.parseLong(stock.getText().toString().trim());
        } catch (NumberFormatException e) {
            value = baseline;
        }
        stock.setText(Long.toString(Math.max(0L, Math.min(1_000_000L, value + delta))));
    }

    void onPhoto(Uri uri) {
        if (uri == null || !visible() || busy || stockOnly || photos.size() >= 5)
            return;
        if (!StoreNetworkState.online(app)) {
            imageState.setText("Necesitas Internet para subir la imagen.");
            return;
        }
        setBusy(true);
        imageState.setText("Subiendo fotografía…");
        StoreImageUploader.upload(app, uri, new StoreImageUploader.Callback() {
            @Override
            public void success(String url) {
                if (!visible())
                    return;
                if (photos.size() < 5 && url != null && url.startsWith("https://"))
                    photos.add(url);
                setBusy(false);
                renderPhotos();
            }

            @Override
            public void failure(String reason) {
                if (!visible())
                    return;
                setBusy(false);
                imageState.setText("No se subió la fotografía: " + reason);
            }
        });
    }

    private int dp(int n) {
        return Math.round(n * app.getResources().getDisplayMetrics().density);
    }

    private void renderPhotos() {
        ImageView main = form.findViewById(R.id.imgStoreEditorMain);
        ProductImageLoader.show(main, photos.isEmpty() ? "" : photos.get(0));
        LinearLayout list = form.findViewById(R.id.llStoreEditorPhotos);
        list.removeAllViews();
        for (int i = 0; i < photos.size(); i++) {
            final int index = i;
            LinearLayout cell = new LinearLayout(host.requireContext());
            cell.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(84),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(6));
            list.addView(cell, lp);
            ImageView image = new ImageView(host.requireContext());
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription(i == 0 ? "Foto principal" : "Foto " + (i + 1));
            cell.addView(image, new LinearLayout.LayoutParams(-1, dp(66)));
            ProductImageLoader.show(image, photos.get(i));
            image.setOnClickListener(v -> {
                if (index < photos.size())
                    ProductImageLoader.show(main, photos.get(index));
            });
            MaterialButton remove = new MaterialButton(host.requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            remove.setText("Quitar");
            remove.setTextSize(11);
            remove.setPadding(0, 0, 0, 0);
            remove.setMinWidth(0);
            remove.setMinimumWidth(0);
            cell.addView(remove, new LinearLayout.LayoutParams(-1, dp(44)));
            remove.setOnClickListener(v -> {
                if (!busy && !stockOnly && !metadataSaved) {
                    photos.remove(index);
                    renderPhotos();
                }
            });
        }
        imageState.setText(photos.size() + "/5 fotografías · JPEG, PNG o WebP, hasta 5 MB.");
        pick.setEnabled(!busy && !stockOnly && photos.size() < 5);
    }

    private void setBusy(boolean value) {
        busy = value;
        save.setEnabled(!value);
        cancel.setEnabled(!value);
        dialog.setCancelable(!value);
        boolean edit = !value && !stockOnly && !metadataSaved;
        name.setEnabled(edit);
        description.setEnabled(edit);
        price.setEnabled(edit);
        category.setEnabled(edit);
        active.setEnabled(edit);
        stock.setEnabled(edit);
        form.findViewById(R.id.btnStoreStockMinus).setEnabled(edit);
        form.findViewById(R.id.btnStoreStockPlus).setEnabled(edit);
        pick.setEnabled(edit && photos.size() < 5);
    }

    private void recoverMode() {
        stockOnly = true;
        save.setText("Reintentar stock");
        int delta = pending.getInt(key + ".delta", 0);
        result.setText("Hay un ajuste pendiente de confirmar (" + (delta > 0 ? "+" : "") + delta
                + "). Reintenta la misma operación antes de modificar este producto.");
        setBusy(false);
    }

    private void submit() {
        if (busy || !sameSession())
            return;
        if (stockOnly) {
            sendPending();
            return;
        }
        String title = name.getText().toString().trim(), detail = description.getText().toString().trim();
        String cat = category.getText().toString();
        if (title.length() < 2 || title.length() > 120) {
            name.setError("Nombre de 2 a 120 caracteres");
            return;
        }
        if (detail.length() > 3000) {
            description.setError("Descripción demasiado larga");
            return;
        }
        if (!Arrays.asList(StoreRepository.CATEGORIES).contains(cat) || "Todas".equals(cat)) {
            category.setError("Elige una categoría");
            return;
        }
        long amount, target;
        try {
            amount = new BigDecimal(price.getText().toString().trim().replace(',', '.')).movePointRight(2)
                    .longValueExact();
            if (amount < 0 || amount > 50_000_000)
                throw new IllegalArgumentException();
        } catch (Exception e) {
            price.setError("Precio válido, máximo 2 decimales");
            return;
        }
        try {
            target = Long.parseLong(stock.getText().toString().trim());
            if (target < 0 || target > 1_000_000 || Math.abs(target - baseline) > 100_000)
                throw new IllegalArgumentException();
        } catch (Exception e) {
            stock.setError("Entre 0 y 1000000; ajuste máximo de 100000");
            return;
        }
        final int delta = (int) (target - baseline);
        boolean online = StoreNetworkState.online(app);
        if (delta != 0 && !online) {
            result.setText("Conéctate para ajustar existencias. No se ha guardado el formulario.");
            return;
        }
        if (!create && delta != 0) {
            StoreProduct current = latest.get();
            if (current == null || current.stock != baseline) {
                result.setText("El stock cambió. Cierra y vuelve a abrir el producto antes de ajustar.");
                return;
            }
        }
        StoreProduct product = new StoreProduct(productId, title, cat, detail, amount, baseline, active.isChecked(),
                new ArrayList<>(photos));
        setBusy(true);
        result.setText(online ? "Guardando producto…" : "Guardado local pendiente de confirmación…");
        repo.saveProduct(product, create, new StoreRepository.Callback() {
            @Override
            public void onSuccess() {
                if (!sameSession())
                    return;
                metadataSaved = true;
                if (delta == 0) {
                    if (!online)
                        StoreSyncNotifier.completed(app);
                    else
                        toast("Producto guardado");
                    dismiss();
                    return;
                }
                if (!pending.edit().putString(key + ".id", StoreRepository.operationId()).putInt(key + ".delta", delta)
                        .commit()) {
                    toast("Producto guardado; no se pudo preparar el ajuste. No se envió stock.");
                    dismiss();
                    return;
                }
                if (visible()) {
                    recoverMode();
                    sendPending();
                } else
                    toast("Producto guardado. Abre su editor para confirmar el ajuste pendiente.");
            }

            @Override
            public void onError(String error) {
                if (visible()) {
                    setBusy(false);
                    result.setText("No se guardó: " + error);
                } else
                    toast("No se confirmó el producto: " + error);
            }
        });
        // Firestore conserva las escrituras de metadatos offline; el callback confirma
        // al reconectar.
        if (!online && delta == 0) {
            toast("Cambio en cola. Se sincronizará al recuperar Internet.");
            dismiss();
        }
    }

    private void sendPending() {
        if (!visible() || !sameSession())
            return;
        String op = pending.getString(key + ".id", "");
        int delta = pending.getInt(key + ".delta", 0);
        if (op.isEmpty() || delta == 0) {
            result.setText("No hay ajuste pendiente. Vuelve a abrir el producto.");
            return;
        }
        if (!StoreNetworkState.online(app)) {
            result.setText("Sin conexión. El ajuste se conserva para reintentar con el mismo ID.");
            return;
        }
        setBusy(true);
        result.setText("Confirmando ajuste con el servidor…");
        repo.stockAdjust(productId, delta, REASON, op, new StoreRepository.ReceiptCallback() {
            @Override
            public void onSuccess(Map<String, Object> receipt) {
                pending.edit().remove(key + ".id").remove(key + ".delta").apply();
                toast("Producto y stock confirmados. El catálogo se actualizará automáticamente.");
                dismiss();
            }

            @Override
            public void onError(String error) {
                if (!visible()) {
                    toast("Ajuste pendiente de confirmar. Reabre el producto.");
                    return;
                }
                recoverMode();
                result.setText("Producto guardado. Ajuste sin confirmar: " + error + ". Reintenta con el mismo ID.");
            }
        });
    }
}
