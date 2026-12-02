package com.example.gym360.feature.store;

import android.app.DatePickerDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.fragment.app.Fragment;
import com.example.gym360.R;
import com.example.gym360.data.repository.StoreRepository;
import com.example.gym360.domain.model.StoreOrder;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Son los filtros sobre el snapshot autorizado del repositorio, sin consultar de nuevo el historial
 */
final class StoreOrderFilters {
    private static final ZoneId ZONE = ZoneId.of("America/El_Salvador");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", new Locale("es", "SV"));
    private static final String[] SORT = { "Fecha: recientes primero", "Fecha: antiguos primero",
            "Importe: menor a mayor", "Importe: mayor a menor" };
    private LocalDate from, to;
    private int sort;
    private String customer = "", customerUid = "";
    private final Fragment owner;
    private final StoreRepository repo;
    private final boolean admin;
    private final TextView summary;
    private final Runnable changed;

    StoreOrderFilters(Fragment owner, View root, StoreRepository repo, boolean admin, Runnable changed) {
        this.owner = owner;
        this.repo = repo;
        this.admin = admin;
        this.changed = changed;
        summary = root.findViewById(R.id.tvOrderFilterSummary);
        root.findViewById(R.id.btnOrderFilters).setOnClickListener(v -> open());
        updateSummary();
    }

    void apply(List<StoreOrder> rows) {
        rows.removeIf(o -> {
            if (!customerUid.isEmpty() && !customerUid.equals(o.userUid))
                return true;
            if (from == null && to == null)
                return false;
            if (o.createdAtMillis <= 0)
                return true;
            LocalDate date = Instant.ofEpochMilli(o.createdAtMillis).atZone(ZONE).toLocalDate();
            return (from != null && date.isBefore(from)) || (to != null && date.isAfter(to));
        });
        Comparator<StoreOrder> recent = Comparator.comparingLong((StoreOrder o) -> o.createdAtMillis).reversed();
        Comparator<StoreOrder> comparator = sort == 1 ? Comparator.comparingLong(o -> o.createdAtMillis)
                : sort == 2 ? Comparator.comparingLong((StoreOrder o) -> o.totalCents).thenComparing(recent)
                : sort == 3
                ? Comparator.comparingLong((StoreOrder o) -> o.totalCents).reversed()
                .thenComparing(recent)
                : recent;
        rows.sort(comparator.thenComparing(o -> o.id));
    }

    private void updateSummary() {
        String text = SORT[sort];
        if (from != null || to != null)
            text += " · " + display(from) + " – " + display(to);
        if (!customer.isEmpty())
            text += "\nCliente: " + customer;
        summary.setText(text);
    }

    private static String display(LocalDate date) {
        return date == null ? "Cualquiera" : DATE.format(date);
    }

    private void pick(LocalDate current, Consumer<LocalDate> result) {
        LocalDate day = current == null ? LocalDate.now(ZONE) : current;
        new DatePickerDialog(owner.requireContext(),
                (view, year, month, date) -> result.accept(LocalDate.of(year, month + 1, date)),
                day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth()).show();
    }

    private void open() {
        StoreUiDialog modal = new StoreUiDialog(owner, "Filtrar pedidos", "Aplicar", "Cancelar");
        View form = LayoutInflater.from(owner.requireContext()).inflate(R.layout.dialog_store_order_filters, modal.body,
                false);
        modal.add(form);
        MaterialButton start = form.findViewById(R.id.btnOrderDateFrom), end = form.findViewById(R.id.btnOrderDateTo);
        MaterialAutoCompleteTextView order = form.findViewById(R.id.spOrderFilterSort);
        EditText client = form.findViewById(R.id.etOrderFilterCustomer);
        form.findViewById(R.id.tilOrderFilterCustomer).setVisibility(admin ? View.VISIBLE : View.GONE);
        final LocalDate[] dates = { from, to };
        final int[] selectedSort = { sort };
        Runnable render = () -> {
            start.setText("Desde: " + display(dates[0]));
            end.setText("Hasta: " + display(dates[1]));
        };
        start.setOnClickListener(v -> pick(dates[0], d -> {
            dates[0] = d;
            render.run();
        }));
        end.setOnClickListener(v -> pick(dates[1], d -> {
            dates[1] = d;
            render.run();
        }));
        form.findViewById(R.id.btnOrderDateClear).setOnClickListener(v -> {
            dates[0] = null;
            dates[1] = null;
            render.run();
        });
        order.setAdapter(new ArrayAdapter<>(owner.requireContext(), android.R.layout.simple_dropdown_item_1line, SORT));
        order.setText(SORT[sort], false);
        order.setOnItemClickListener((p, v, position, id) -> selectedSort[0] = position);
        client.setText(customer);
        form.findViewById(R.id.btnOrderFilterReset).setOnClickListener(v -> {
            dates[0] = null;
            dates[1] = null;
            selectedSort[0] = 0;
            client.setText("");
            order.setText(SORT[0], false);
            render.run();
        });
        render.run();
        modal.positive.setOnClickListener(v -> {
            if (dates[0] != null && dates[1] != null && dates[0].isAfter(dates[1])) {
                Toast.makeText(owner.requireContext(), "La fecha inicial debe ser anterior o igual a la final",
                        Toast.LENGTH_LONG).show();
                return;
            }
            String query = admin ? client.getText().toString().trim() : "";
            Consumer<String> finish = resolved -> {
                if (!modal.dialog.isShowing() || owner.getView() == null)
                    return;
                from = dates[0];
                to = dates[1];
                sort = selectedSort[0];
                customer = query;
                customerUid = resolved;
                updateSummary();
                modal.dialog.dismiss();
                changed.run();
            };
            if (!query.contains("@")) {
                finish.accept(query);
                return;
            }
            modal.positive.setEnabled(false);
            client.setEnabled(false);
            repo.resolveCustomer(query, new StoreRepository.ReceiptCallback() {
                @Override
                public void onSuccess(Map<String, Object> result) {
                    Object uid = result.get("uid");
                    if (uid instanceof String && !((String) uid).isEmpty())
                        finish.accept((String) uid);
                    else
                        onError("No se encontró un UID válido.");
                }

                @Override
                public void onError(String error) {
                    if (!modal.dialog.isShowing() || owner.getView() == null)
                        return;
                    modal.positive.setEnabled(true);
                    client.setEnabled(true);
                    client.setError(error);
                }
            });
        });
        modal.show();
    }
}
