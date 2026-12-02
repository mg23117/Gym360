package com.example.gym360.feature.store;

import android.app.Activity;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import com.example.gym360.R;
import com.example.gym360.data.utils.ProductImageLoader;
import com.example.gym360.domain.model.StoreProduct;
import com.example.gym360.data.repository.StoreRepository;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class StoreProductDetails {
    private StoreProductDetails() {
    }

    public static void show(Fragment fragment, StoreProduct p, boolean admin, Runnable action) {
        if (!fragment.isAdded())
            return;
        View content = LayoutInflater.from(fragment.requireContext()).inflate(R.layout.dialog_store_product_detail,
                null);
        ((TextView) content.findViewById(R.id.tvStoreDetailName)).setText(p.name);
        ((TextView) content.findViewById(R.id.tvStoreDetailCategory)).setText(p.category + " · ID: " + p.id);
        ((TextView) content.findViewById(R.id.tvStoreDetailPrice)).setText(StoreRepository.money(p.priceCents));
        ((TextView) content.findViewById(R.id.tvStoreDetailDescription)).setText(
                p.description.isEmpty() ? "Sin descripción adicional." : p.description);
        ((TextView) content.findViewById(R.id.tvStoreDetailStock)).setText("Disponibles: " + p.stock);
        LinearLayout photos = content.findViewById(R.id.llStoreDetailPhotos);
        if (p.imageUrls.isEmpty()) {
            ImageView placeholder = new ImageView(fragment.requireContext());
            placeholder.setImageResource(android.R.drawable.ic_menu_gallery);
            photos.addView(placeholder, new LinearLayout.LayoutParams(dp(fragment, 160), dp(fragment, 160)));
        } else {
            for (String url : p.imageUrls) {
                ImageView image = new ImageView(fragment.requireContext());
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(fragment, 180), dp(fragment, 165));
                lp.setMargins(0, 0, dp(fragment, 8), 0);
                photos.addView(image, lp);
                ProductImageLoader.show(image, url);
            }
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(fragment.requireContext()).setView(content).create();
        View activityRoot = fragment.requireActivity().getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 31) {
            activityRoot.setRenderEffect(RenderEffect.createBlurEffect(14f, 14f, Shader.TileMode.CLAMP));
        }
        dialog.setOnDismissListener(d -> {
            if (Build.VERSION.SDK_INT >= 31)
                activityRoot.setRenderEffect(null);
        });
        content.findViewById(R.id.btnStoreDetailClose).setOnClickListener(v -> dialog.dismiss());
        com.google.android.material.button.MaterialButton button = content.findViewById(R.id.btnStoreDetailAction);
        button.setText(admin ? "Editar producto" : "Añadir al carrito");
        button.setEnabled(admin || p.stock > 0);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        dialog.show();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    }

    private static int dp(Fragment f, int d) {
        return (int) (d * f.getResources().getDisplayMetrics().density + .5f);
    }
}
