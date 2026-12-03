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
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", new Locale("es", "SV"));
    private static final String[] SORT = { "Fecha: recientes primero", "Fecha: antiguos primero",
            "Importe: menor a mayor", "Importe: mayor a menor" };
    private static final String[] ALL_CODES = { "", "PENDING", "READY", "DELIVERED", "CANCELLED", "REFUNDED" };
    private static final String[] PENDING_CODES = { "", "PENDING", "READY" };
    private static final String[] HISTORY_CODES = { "", "DELIVERED", "CANCELLED", "REFUNDED" };
    private LocalDate from, to;
    private int sort, section;
    private String customer = "", customerUid = "";
    private String pendingStatus = "", historyStatus = "", clientStatus = "";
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
        updateSummary(-1, -1);
    }

    void setSection(int section) {
        this.section = section;
    }

    private String status() {
        return !admin ? clientStatus : section == 2 ? historyStatus : pendingStatus;
    }

    private void setStatus(String value) {
        if (!admin)
            clientStatus = value;
        else if (section == 2)
            historyStatus = value;
        else
            pendingStatus = value;
    }

    private String[] statuses() {
        return !admin ? ALL_CODES : section == 2 ? HISTORY_CODES : PENDING_CODES;
    }

    private static String label(String code) {
        switch (code) {
            case "PENDING":
                return "Pendientes de preparación";
            case "READY":
                return "Listos para retirar";
            case "DELIVERED":
                return "Entregados";
            case "CANCELLED":
                return "Cancelados";
            case "REFUNDED":
                return "Reembolsados";
            default:
                return "Todos los estados";
        }
    }

    void apply(List<StoreOrder> rows) {
        int before = rows.size();
        StoreOrderFilterLogic.apply(rows, from, to, sort, customerUid, status());
        updateSummary(rows.size(), before);
    }

    private void updateSummary(int count, int before) {
        String text = SORT[sort];
        if (from != null || to != null)
            text += "\nFecha: " + display(from) + " – " + display(to);
        text += "\nEstado: " + label(status());
        if (!customer.isEmpty())
            text += "\nCliente: " + customer;
        if (count >= 0)
            text += "\n" + count + " de " + before + " operaciones";
        summary.setText(text);
    }

    private static String display(LocalDate date) {
        return date == null ? "Cualquiera" : DATE.format(date);
    }

    private void pick(LocalDate current, Consumer<LocalDate> result) {
        LocalDate day = current == null ? LocalDate.now(StoreOrderFilterLogic.ZONE) : current;
        new DatePickerDialog(owner.requireContext(),
                (view, year, month, date) -> result.accept(LocalDate.of(year, month + 1, date)),
                day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth()).show();
    }

    private void choose(String title, String[] labels, int index, java.util.function.IntConsumer selected) {
        new MaterialAlertDialogBuilder(owner.requireContext()).setTitle(title)
                .setSingleChoiceItems(labels, index, (dialog, which) -> {
                    selected.accept(which);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void open() {
        StoreUiDialog modal = new StoreUiDialog(owner, "Filtrar pedidos", "Aplicar", "Cancelar");
        View form = LayoutInflater.from(owner.requireContext()).inflate(R.layout.dialog_store_order_filters, modal.body,
                false);
        modal.add(form);
        MaterialButton start = form.findViewById(R.id.btnOrderDateFrom), end = form.findViewById(R.id.btnOrderDateTo);
        MaterialButton order = form.findViewById(R.id.btnOrderFilterSort),
                state = form.findViewById(R.id.btnOrderFilterStatus);
        EditText client = form.findViewById(R.id.etOrderFilterCustomer);
        form.findViewById(R.id.tilOrderFilterCustomer).setVisibility(admin ? View.VISIBLE : View.GONE);
        final LocalDate[] dates = { from, to };
        final int[] selectedSort = { sort };
        final String[] codes = statuses(), labels = new String[codes.length];
        final int[] selectedState = { 0 };
        for (int i = 0; i < codes.length; i++) {
            labels[i] = label(codes[i]);
            if (codes[i].equals(status()))
                selectedState[0] = i;
        }
        Runnable render = () -> {
            start.setText("Desde: " + display(dates[0]));
            end.setText("Hasta: " + display(dates[1]));
            order.setText(SORT[selectedSort[0]]);
            state.setText(labels[selectedState[0]]);
        };
        start.setOnClickListener(v -> pick(dates[0], d -> {
            dates[0] = d;
            render.run();
        }));
        end.setOnClickListener(v -> pick(dates[1], d -> {
            dates[1] = d;
            render.run();
        }));
        order.setOnClickListener(v -> choose("Ordenar por", SORT, selectedSort[0], i -> {
            selectedSort[0] = i;
            render.run();
        }));
        state.setOnClickListener(v -> choose("Estado del pedido", labels, selectedState[0], i -> {
            selectedState[0] = i;
            render.run();
        }));
        form.findViewById(R.id.btnOrderDateClear).setOnClickListener(v -> {
            dates[0] = null;
            dates[1] = null;
            render.run();
        });
        client.setText(customer);
        form.findViewById(R.id.btnOrderFilterReset).setOnClickListener(v -> {
            dates[0] = null;
            dates[1] = null;
            selectedSort[0] = 0;
            selectedState[0] = 0;
            client.setText("");
            render.run();
        });
        render.run();
        final int openedSection = section;
        modal.positive.setOnClickListener(v -> {
            if (dates[0] != null && dates[1] != null && dates[0].isAfter(dates[1])) {
                Toast.makeText(owner.requireContext(), "La fecha inicial debe ser anterior o igual a la final",
                        Toast.LENGTH_LONG).show();
                return;
            }
            String query = admin ? client.getText().toString().trim() : "";
            // Capturar el formulario exactamente como se confirmó, incluso si la búsqueda
            // es asíncrona.
            final LocalDate chosenFrom = dates[0], chosenTo = dates[1];
            final int chosenSort = selectedSort[0];
            final String chosenStatus = codes[selectedState[0]];
            Consumer<String> finish = resolved -> {
                if (!modal.dialog.isShowing() || owner.getView() == null || section != openedSection)
                    return;
                from = chosenFrom;
                to = chosenTo;
                sort = chosenSort;
                customer = query;
                customerUid = resolved;
                setStatus(chosenStatus);
                changed.run();
                modal.dialog.dismiss();
            };
            if (!query.contains("@")) {
                finish.accept(query);
                return;
            }
            if (query.equals(customer) && !customerUid.isEmpty()) {
                finish.accept(customerUid);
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
