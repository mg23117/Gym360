package com.example.gym360.feature.exercises;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.example.gym360.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Es un modal compartido con StoreFragment. */
final class ExerciseDialog {
    final AlertDialog dialog;
    final MaterialButton positive, negative;
    final LinearLayout body;
    private final Context context;
    Runnable afterDismiss;

    ExerciseDialog(Fragment owner, String title, String accept, String cancel) {
        context = owner.requireContext();
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_store_ui, null);
        ((TextView) root.findViewById(R.id.tvStoreModalTitle)).setText(title);
        body = root.findViewById(R.id.llStoreModalBody);
        positive = root.findViewById(R.id.btnStoreModalPositive);
        negative = root.findViewById(R.id.btnStoreModalNegative);
        positive.setText(accept == null ? "" : accept);
        positive.setVisibility(accept == null ? View.GONE : View.VISIBLE);
        negative.setText(cancel == null ? "" : cancel);
        negative.setVisibility(cancel == null ? View.GONE : View.VISIBLE);
        dialog = new MaterialAlertDialogBuilder(context).setView(root).create();
        positive.setOnClickListener(v -> dialog.dismiss());
        negative.setOnClickListener(v -> dialog.dismiss());
        LifecycleOwner lifecycle = owner.getViewLifecycleOwner();
        DefaultLifecycleObserver observer = new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(LifecycleOwner source) {
                dialog.dismiss();
            }
        };
        lifecycle.getLifecycle().addObserver(observer);
        dialog.setOnDismissListener(d -> {
            lifecycle.getLifecycle().removeObserver(observer);
            if (afterDismiss != null)
                afterDismiss.run();
        });
    }

    void add(View content) {
        body.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void message(String text) {
        TextView view = new TextView(context);
        view.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_primary));
        view.setTextSize(16);
        view.setText(text);
        add(view);
    }

    void show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    static void message(Fragment owner, String title, String text) {
        ExerciseDialog modal = new ExerciseDialog(owner, title, "Cerrar", null);
        modal.message(text);
        modal.show();
    }
}
