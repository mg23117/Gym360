package com.example.gym360.feature.attendances.admin;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gym360.R;
import com.example.gym360.core.auth.AdminAttendanceSession;
import com.example.gym360.domain.model.AdminAttendanceItem;
import com.example.gym360.domain.model.Attendance;
import com.example.gym360.domain.model.AttendanceTime;
import com.example.gym360.domain.model.UserProfile;
import com.example.gym360.domain.repository.AdminAttendanceRepository;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

//Pantalla administrativa para gestionar las asistencias de Gym360.
// Permite buscar clientes, consultar sus historiales, registrar, editar y eliminar asistencias.
// Todas las operaciones se realizan mediante el ViewModel y el repositorio Offline-First.
// Los datos provienen de Room y WorkManager se encarga de sincronizar las operaciones pendientes con Firestore.

public final class AdminAttendanceFragment extends Fragment {
    private AdminAttendanceViewModel viewModel;
    private AdminAttendanceClientAdapter clientAdapter;
    private EditText search;
    private TextView total;
    private TextView empty;
    private TextView pendingStatus;
    private String adminUid;

    private Integer lastPendingCount;

    // Directorio completo utilizado para realizar búsquedas locales.
    private List<UserProfile> allClients = new ArrayList<>();

    // Referencias a los modales para evitar fugas de memoria.
    private AlertDialog historyDialog;

    private AlertDialog formDialog;

    private AlertDialog deleteDialog;

    private DatePickerDialog datePicker;

    private TimePickerDialog timePicker;

    // Observador específico del historial abierto.
    private LiveData<List<AdminAttendanceItem>> historySource;

    private Observer<List<AdminAttendanceItem>> historyObserver;

    private static final DateTimeFormatter STORAGE_TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US);

    private static final ZoneId GYM_ZONE =
            ZoneId.of("America/El_Salvador");

    public AdminAttendanceFragment() {

        super(R.layout.fragment_admin_attendances);
    }

    // INICIALIZACIÓN DE LA PANTALLA
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        search = view.findViewById(R.id.etSearchAttendanceClient);
        total = view.findViewById(R.id.tvAttendanceClientTotal);
        empty = view.findViewById(R.id.tvAttendanceClientsEmpty);
        pendingStatus = view.findViewById(R.id.tvAttendancePendingSync);
        RecyclerView recycler = view.findViewById(R.id.recyclerAttendanceClients);
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        adminUid = current == null ? null : current.getUid();

        // No mostrar información administrativa sin autorización.
        if (!ensureAuthorized()) {
            return;
        }

        viewModel = new ViewModelProvider(this, new AdminAttendanceViewModel.Factory(requireContext(), adminUid)).get(AdminAttendanceViewModel.class);

        // Detectar la pérdida de permisos mientras la pantalla está abierta.
        // Si se revoca la autorización, cerrar los modales y ocultar los datos.
        AdminAttendanceSession.observeAuthorization().observe(getViewLifecycleOwner(), authorizedUid -> {
                    if (!AdminAttendanceSession.isAuthorized(adminUid)) {
                        ensureAuthorized();
                    }
                }
        );

        // Configurar las acciones de cada tarjeta.
        clientAdapter = new AdminAttendanceClientAdapter(new AdminAttendanceClientAdapter.Listener() {
                    @Override
                    public void onViewHistory(UserProfile client) {
                        showHistory(client);
                    }
                    @Override
                    public void onRegister(UserProfile client) {
                        showEditor(client, null);
                    }
                }
        );

        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(clientAdapter);

        // Observar el directorio de clientes almacenado en Room.
        viewModel.getClients().observe(getViewLifecycleOwner(), clients -> {
                    if (!ensureAuthorized()) return;
                    allClients = clients == null
                            ? new ArrayList<>()
                            : new ArrayList<>(clients);
                    applyFilter();
                }
        );

        // Mostrar la cantidad de cambios pendientes.
        viewModel.getPendingCount().observe(getViewLifecycleOwner(), count -> {
                    if (!ensureAuthorized()) return;
                    int pendingCount = count == null ? 0 : count;

                    pendingStatus.setVisibility(pendingCount > 0
                                    ? View.VISIBLE
                                    : View.GONE
                    );

                    pendingStatus.setText(pendingCount == 1
                                    ? "1 cambio pendiente de sincronización."
                                    : pendingCount
                                    + " cambios pendientes de sincronización."
                    );

                    // Notificar cuando se terminaron de sincronizar.
                    if (lastPendingCount != null && lastPendingCount > 0 && pendingCount == 0) {
                        Snackbar.make(view, "Asistencias sincronizadas correctamente", Snackbar.LENGTH_SHORT).show();
                    }
                    lastPendingCount = pendingCount;
                }
        );

        // Actualizar el listado cuando cambia el texto de búsqueda.
        search.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        viewModel.sync(); // Solicitar actualización de clientes y asistencias.
    }


    // BÚSQUEDA DE CLIENTES
    // Filtra los clientes por nombre o UID.
    // La búsqueda es local y no realiza consultas a Firestore por cada carácter ingresado.
    private void applyFilter() {

        if (clientAdapter == null || search == null) return;
        if (!ensureAuthorized()) return;

        String query = search.getText() == null
                ? ""
                : normalize(search.getText().toString().trim());

        List<UserProfile> filtered = new ArrayList<>();

        for (UserProfile client : allClients) {
            String name = normalize(client.getFullName());
            String uid = normalize(client.getUid());

            if (query.isEmpty() || name.contains(query) || uid.contains(query)) {
                filtered.add(client);
            }
        }
        clientAdapter.submitList(filtered);

        total.setText(query.isEmpty()
                        ? allClients.size()
                        + (allClients.size() == 1
                        ? " cliente" : " clientes")

                        : filtered.size()
                        + " de "
                        + allClients.size()
                        + " clientes"
        );

        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);

        empty.setText(allClients.isEmpty()
                        ? "No hay clientes guardados. "
                        + "Comprueba la conexión para actualizar."

                        : "No hay clientes que coincidan "
                        + "con la búsqueda."
        );
    }

    // Normaliza el texto para permitir búsquedas sin distinguir mayúsculas, minúsculas ni tildes.
    // Ejemplo: Jose encuentra a José.

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }


    // MODAL DE HISTORIAL
    // Abre el historial del cliente seleccionado.
    // Observa las asistencias confirmadas y pendientes utilizando el repositorio administrativo.
    private void showHistory(UserProfile client) {

        if (!ensureAuthorized()) return;

        // Evitar tener varios historiales abiertos.
        if (historyDialog != null) {
            historyDialog.dismiss();
        }

        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_admin_attendance_history, null);
        TextView name = content.findViewById(R.id.tvHistoryClientName);
        TextView uid = content.findViewById(R.id.tvHistoryClientUid);
        TextView historyEmpty = content.findViewById(R.id.tvAdminAttendanceHistoryEmpty);
        name.setText(client.getFullName());
        uid.setText("UID: " + client.getUid());
        RecyclerView recycler = content.findViewById(R.id.recyclerAdminAttendanceHistory);

        AdminAttendanceHistoryAdapter historyAdapter = new AdminAttendanceHistoryAdapter(new AdminAttendanceHistoryAdapter.Listener() {
                            @Override
                            public void onEdit(Attendance attendance) {
                                showEditor(client, attendance);
                            }

                            @Override
                            public void onDelete(Attendance attendance) {
                                confirmDelete(attendance);
                            }
                        }
                );
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(historyAdapter);

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(content).create();

        historyDialog = dialog;

        content.findViewById(R.id.btnCloseAttendanceHistory).setOnClickListener(v -> dialog.dismiss());

        content.findViewById(R.id.btnCancelAttendanceHistory).setOnClickListener(v -> dialog.dismiss());

        // Retirar el observador al cerrar el modal.
        dialog.setOnDismissListener(ignored -> {
            stopHistoryObservation();

            if (historyDialog == dialog) {
                historyDialog = null;
            }
        });
        showCustomDialog(dialog);

        // Limitar la altura del listado en pantallas pequeñas.
        View listContainer = content.findViewById(R.id.historyAttendanceListContainer);

        int screenHeight = getResources().getDisplayMetrics().heightPixels;

        listContainer.getLayoutParams().height = Math.min(dp(320), screenHeight * 42 / 100);

        listContainer.requestLayout();

        // Observar el historial desde Room.
        historySource = viewModel.getHistory(client.getUid());

        historyObserver = items -> {
            if (!dialog.isShowing()) return;

            if (!ensureAuthorized()) return;

            List<AdminAttendanceItem> list = items == null
                    ? new ArrayList<>()
                    : new ArrayList<>(items);

            historyAdapter.submitList(list);

            historyEmpty.setVisibility(list.isEmpty()
                            ? View.VISIBLE
                            : View.GONE
            );

            historyEmpty.setText("Este cliente aún no tiene asistencias guardadas.");
        };

        historySource.observe(getViewLifecycleOwner(), historyObserver);
    }

    // Elimina la observación del historial al cerrar el modal.
    // Evita acumular observadores al abrir diferentes clientes.
    private void stopHistoryObservation() {

        if (historySource != null && historyObserver != null) {
            historySource.removeObserver(historyObserver);
        }

        historySource = null;
        historyObserver = null;
    }


    // FORMULARIO DE REGISTRO Y EDICIÓN
    /** Abre el mismo formulario para dos operaciones:
     * existing == null: registrar asistencia.
     * existing != null: editar asistencia.
     * El UID del cliente nunca puede modificarse.
     */
    private void showEditor(UserProfile client, @Nullable Attendance existing) {
        if (!ensureAuthorized()) return;
        if (formDialog != null) return;

        boolean editing = existing != null;

        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_admin_attendance_form, null);

        TextView title = form.findViewById(R.id.tvAttendanceFormTitle);
        TextView name = form.findViewById(R.id.tvAttendanceFormClientName);
        TextView uid = form.findViewById(R.id.tvAttendanceFormClientUid);
        TextView error = form.findViewById(R.id.tvAttendanceFormError);
        MaterialButton dateButton = form.findViewById(R.id.btnSelectAttendanceDate);
        MaterialButton timeButton = form.findViewById(R.id.btnSelectAttendanceTime);
        MaterialButton save = form.findViewById(R.id.btnSaveAdminAttendance);
        MaterialButton cancel = form.findViewById(R.id.btnCancelAdminAttendance);

        title.setText(editing ? "Editar asistencia" : "Registrar asistencia");

        save.setText(editing ? "Editar" : "Registrar");

        name.setText(client.getFullName());

        uid.setText("UID: " + client.getUid());

        // Mantener separados los valores seleccionados y los textos visibles de los botones.
        // El arreglo permite modificar el valor desde  los callbacks de DatePicker y TimePicker.

        final String[] selectedDate = {
                editing ? existing.getDate() : null
        };

        final String[] selectedTime = {
                editing ? existing.getTime() : null
        };

        // Precargar los datos al editar una asistencia.
        if (editing) {
            dateButton.setText(AdminAttendanceHistoryAdapter.formatDate(selectedDate[0]));
            timeButton.setText(AdminAttendanceHistoryAdapter.formatTime(selectedTime[0]));
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(form).create();

        formDialog = dialog;

        // Abrir calendario.
        dateButton.setOnClickListener(v -> {
            if (!ensureAuthorized()) return;
            LocalDate initial = selectedDate[0] == null
                    ? LocalDate.parse(AttendanceTime.today())
                    : LocalDate.parse(selectedDate[0]);

            datePicker = new DatePickerDialog(requireContext(),
                    (picker, year, month, day) -> {

                        // Los meses de DatePicker comienzan en cero.
                        selectedDate[0] = LocalDate.of(year, month + 1, day).toString();
                        dateButton.setText(AdminAttendanceHistoryAdapter.formatDate(selectedDate[0]));
                        error.setVisibility(View.GONE);
                    },

                    initial.getYear(),
                    initial.getMonthValue() - 1,
                    initial.getDayOfMonth()
            );

            // Limitar el calendario al día actual del gimnasio. No permite registrar asistencias en fechas futuras.
            LocalDate today = LocalDate.parse(AttendanceTime.today());

            datePicker.getDatePicker().setMaxDate(
                    today.atStartOfDay(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
            );

            datePicker.setOnDismissListener(ignored -> datePicker = null);
            datePicker.show();
        });

        // Abrir reloj en formato de 12 horas.
        timeButton.setOnClickListener(v -> {

            if (!ensureAuthorized()) return;

            LocalTime initial = selectedTime[0] == null
                    ? LocalTime.now(GYM_ZONE)
                    : LocalTime.parse(selectedTime[0]);

            timePicker = new TimePickerDialog(requireContext(),
                    (picker, hour, minute) -> {

                        // Guardar en formato HH:mm:ss.
                        selectedTime[0] = LocalTime.of(hour, minute, 0).format(STORAGE_TIME);
                        timeButton.setText(AdminAttendanceHistoryAdapter.formatTime(selectedTime[0]));
                        error.setVisibility(View.GONE);
                    },

                    initial.getHour(),
                    initial.getMinute(),

                    // false: mostrar reloj de 12 horas.
                    false
            );
            timePicker.setOnDismissListener(ignored -> timePicker = null);
            timePicker.show();
        });

        cancel.setOnClickListener(v -> dialog.dismiss());

        // Validar y guardar la asistencia mediante el ViewModel.
        save.setOnClickListener(v -> {

            if (!ensureAuthorized()) return;

            if (selectedDate[0] == null || selectedTime[0] == null) {
                error.setText("Debes seleccionar la fecha y la hora.");
                error.setVisibility(View.VISIBLE);
                return;
            }

            error.setVisibility(View.GONE);

            // Evitar operaciones duplicadas por pulsaciones rápidas.
            save.setEnabled(false);
            cancel.setEnabled(false);
            dateButton.setEnabled(false);
            timeButton.setEnabled(false);

            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);

            AdminAttendanceRepository.Callback callback = new AdminAttendanceRepository.Callback() {
                        @Override
                        public void onSuccess() {

                            if (!isAdded() || getView() == null || formDialog != dialog) {
                                return;
                            }

                            dialog.dismiss();

                            if (!ensureAuthorized()) return;

                            showMessage(editing
                                            ? "Asistencia actualizada localmente."
                                            : "Asistencia registrada localmente."
                            );

                            // Si el historial está abierto, su LiveData se actualiza automáticamente.
                        }

                        @Override
                        public void onError(String message) {

                            if (!isAdded() || getView() == null || formDialog != dialog) {
                                return;
                            }

                            save.setEnabled(true);
                            cancel.setEnabled(true);
                            dateButton.setEnabled(true);
                            timeButton.setEnabled(true);

                            dialog.setCancelable(true);
                            dialog.setCanceledOnTouchOutside(true);

                            error.setText(message);

                            error.setVisibility(View.VISIBLE);
                        }
                    };

            if (editing) {
                viewModel.update(existing.getId(), client.getUid(), selectedDate[0], selectedTime[0], callback);
            } else {
                viewModel.create(client.getUid(), selectedDate[0], selectedTime[0], callback);
            }
        });

        dialog.setOnDismissListener(ignored -> {
            if (formDialog == dialog) {
                formDialog = null;
            }
        });
        showCustomDialog(dialog);
    }

    // CONFIRMACIÓN DE ELIMINACIÓN
    // Solicita confirmación antes de eliminar una asistencia.
    // La eliminación se almacena como PENDING_DELETE hasta que Firestore confirme la operación.
    private void confirmDelete(Attendance attendance) {
        if (!ensureAuthorized()) return;
        if (deleteDialog != null) return;
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Eliminar asistencia")
                .setMessage(
                        "¿Deseas eliminar esta asistencia?\n\n"
                                + "Fecha: "
                                + AdminAttendanceHistoryAdapter.formatDate(
                                attendance.getDate()
                        )
                                + "\nHora: "
                                + AdminAttendanceHistoryAdapter.formatTime(
                                attendance.getTime()
                        )
                                + "\n\nEl cambio se guardará localmente "
                                + "y se sincronizará con Firestore."
                )

                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", null)
                .create();

        deleteDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (deleteDialog == dialog) {
                deleteDialog = null;
            }
        });

        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                        if (!ensureAuthorized()) return;

                        button.setEnabled(false);

                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);

                        dialog.setCancelable(false);
                        dialog.setCanceledOnTouchOutside(false);

                        viewModel.delete(attendance.getId(), attendance.getUserId(), new AdminAttendanceRepository.Callback() {
                                    @Override
                                    public void onSuccess() {

                                        if (!isAdded() || getView() == null || deleteDialog != dialog) {
                                            return;
                                        }
                                        dialog.dismiss();
                                        if (!ensureAuthorized()) return;
                                        showMessage("Asistencia eliminada localmente.");
                                    }

                                    @Override
                                    public void onError(String message) {

                                        if (!isAdded() || getView() == null || deleteDialog != dialog) {
                                            return;
                                        }

                                        button.setEnabled(true);
                                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                                        dialog.setCancelable(true);
                                        dialog.setCanceledOnTouchOutside(true);
                                        showMessage(message);
                                    }
                                }
                        );
                    });
        });
        dialog.show();
    }


    // SEGURIDAD Y UTILIDADES
    // Comprueba que el administrador actual sigue autorizado.
    // Si perdió la autorización, oculta el directorio y cierra los modales administrativos
    private boolean ensureAuthorized() {
        if (AdminAttendanceSession.isAuthorized(adminUid)) {
            return true;
        }
        closeDialogs();
        allClients.clear();
        if (clientAdapter != null) {
            clientAdapter.submitList(new ArrayList<>());
        }

        if (search != null) search.setEnabled(false);

        if (pendingStatus != null) {
            pendingStatus.setVisibility(View.GONE);
        }

        if (total != null) {
            total.setText("Acceso administrativo no disponible");
        }

        if (empty != null) {
            empty.setVisibility(View.VISIBLE);
            empty.setText("Debes verificar tus permisos. " + "Vuelve a iniciar sesión con conexión a internet.");
        }

        return false;
    }

    // Aplica el fondo transparente al AlertDialog.
    // La apariencia del modal proviene de GymModalContainer.
    private void showCustomDialog(AlertDialog dialog) {
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

            int screenWidth = getResources().getDisplayMetrics().widthPixels;

            window.setLayout(Math.min(screenWidth - dp(32), dp(480)), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // Convierte dp a píxeles según la densidad del dispositivo.
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // Mostrar mensajes sin interrumpir el flujo del administrador.
    private void showMessage(String message) {
        Context context = getContext();
        if (context != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        }
    }

    // Cierra los selectores y modales abiertos.
    // También elimina los observadores del historial.
    private void closeDialogs() {
        if (datePicker != null) datePicker.dismiss();
        if (timePicker != null) timePicker.dismiss();
        if (deleteDialog != null) deleteDialog.dismiss();
        if (formDialog != null) formDialog.dismiss();
        if (historyDialog != null) historyDialog.dismiss();
        stopHistoryObservation();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() != null) {
            ensureAuthorized();
        }
    }

    // Liberar los recursos visuales al destruir la vista.
    // Las operaciones guardadas en Room y los trabajos de nWorkManager pueden continuar independientemente del Fragment.
    @Override
    public void onDestroyView() {
        closeDialogs();
        clientAdapter = null;
        search = null;
        total = null;
        empty = null;
        pendingStatus = null;
        lastPendingCount = null;
        super.onDestroyView();
    }
}
