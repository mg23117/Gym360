
package com.example.gym360.feature.attendances;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gym360.R;
import com.example.gym360.data.sync.AttendanceAutoSync;
import com.example.gym360.domain.model.Attendance;
import com.example.gym360.feature.attendances.list.AttendanceAdapter;
import com.example.gym360.feature.attendances.list.AttendanceDonutView;
import com.example.gym360.feature.attendances.list.AttendanceViewModel;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Fragment encargado de mostrar el módulo de asistencias del cliente de Gym360.
// Presenta un resumen mensual, filtros por mes y año, gráfico circular e historial en forma de línea de tiempo.
// La información se obtiene exclusivamente desde Room mediante el ViewModel y se mantiene actualizada utilizando AttendanceAutoSync.

public class ClientAttendancesFragment extends Fragment {

    // Nombres de los meses utilizados en el selector horizontal.
    private static final String[] MONTHS = {"Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"};

    private static final String[] FULL_MONTHS = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"};

    private AttendanceViewModel viewModel;
    private AttendanceAdapter adapter;
    private AttendanceAutoSync autoSync;
    // Referencias a los componentes de la interfaz.
    private TextView totalText;
    private TextView distinctDaysText;
    private TextView yearText;
    private TextView syncStatus;
    private AttendanceDonutView donutView;
    private RecyclerView recyclerView;
    private LinearLayout emptyView;
    private LinearLayout monthsContainer;
    private HorizontalScrollView monthsScroll;
    // Permite actualizar visualmente el mes seleccionado.
    private final List<TextView> monthViews = new ArrayList<>();

    // ==========================================
    // CONSTRUCTOR
    // ==========================================
    public ClientAttendancesFragment() {
        super(R.layout.fragment_client_attendances);
    }

    // ==========================================
    // INICIALIZACIÓN DE LA PANTALLA
    // ==========================================
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        bindViews(view); // Obtener las referencias de los componentes XML.
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser(); // Obtener la sesión activa de Firebase Auth.

        if (user == null) {
            syncStatus.setText("Inicia sesión para consultar tus asistencias");
            Toast.makeText(requireContext(), "Debes iniciar sesión", Toast.LENGTH_LONG).show();
            return;
        }
        String uid = user.getUid();

        // Crear el ViewModel utilizando su Factory.
        AttendanceViewModel.Factory factory = new AttendanceViewModel.Factory(requireContext(), uid);

        viewModel = new ViewModelProvider(this, factory).get(AttendanceViewModel.class);

        setupRecyclerView(); // Configurar el historial.
        setupMonths(); // Generar el selector horizontal de meses.
        setupActions(view); // Configurar los botones del selector de año.
        observeData();// Observar los cambios del periodo y de las asistencias.
        setupAutoSync(uid); // Configurar la sincronización automática.
    }

    // Obtiene las referencias de las vistas utilizadas por el Fragment.
    private void bindViews(View view) {
        totalText = view.findViewById(R.id.tvAttendanceTotal);
        distinctDaysText = view.findViewById(R.id.tvAttendanceDistinctDays);
        yearText = view.findViewById(R.id.tvAttendanceYear);
        syncStatus = view.findViewById(R.id.tvAttendanceSyncStatus);
        donutView = view.findViewById(R.id.attendanceDonut);
        recyclerView = view.findViewById(R.id.rvAttendances);
        emptyView = view.findViewById(R.id.llAttendanceEmpty);
        monthsContainer = view.findViewById(R.id.llAttendanceMonths);
        monthsScroll = view.findViewById(R.id.attendanceMonthsScroll);
    }

    // ==========================================
    // CONFIGURACIÓN DEL HISTORIAL
    // ==========================================
    // Configura el RecyclerView y el Adapter que mostrarán las asistencias ordenadas cronológicamente.
    private void setupRecyclerView() {
        adapter = new AttendanceAdapter();
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);
    }

    // ==========================================
    // SELECTOR DE MESES
    // ==========================================
    //Genera dinámicamente los doce meses del año.
    // Cada mes se representa mediante un TextView seleccionable, utilizando el fondo definido en bg_attendance_month.xml.
    private void setupMonths() {

        monthsContainer.removeAllViews();
        monthViews.clear();
        Typeface font = ResourcesCompat.getFont(requireContext(), R.font.main_font);

        if (font == null) {
            font = Typeface.DEFAULT;
        }

        // Color de texto según el modo día o noche.
        int normalColor = ContextCompat.getColor(requireContext(), R.color.text_primary);

        // El mes seleccionado siempre tendrá texto blanco porque utiliza el fondo rosa institucional.
        ColorStateList textColors = new ColorStateList(
                new int[][] {new int[] { android.R.attr.state_selected }, new int[] {}},
                new int[] {android.graphics.Color.WHITE, normalColor}
        );

        for (int index = 0; index < MONTHS.length; index++) {
            final int monthNumber = index + 1; // Los meses de YearMonth se representan del 1 al 12.

            TextView monthView = new TextView(requireContext());

            monthView.setText(MONTHS[index]);
            monthView.setContentDescription(FULL_MONTHS[index]);
            monthView.setTextSize(14);
            monthView.setTypeface(font, Typeface.BOLD);
            monthView.setTextColor(textColors);
            monthView.setGravity(Gravity.CENTER);

            monthView.setMinHeight(dp(48));
            monthView.setMinWidth(dp(54));

            monthView.setPadding(dp(12), dp(8), dp(12), dp(8));
            monthView.setBackgroundResource(R.drawable.bg_attendance_month);

            monthView.setClickable(true);
            monthView.setFocusable(true);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);

            params.setMarginEnd(dp(4));
            monthView.setLayoutParams(params);

            // Al seleccionar un mes, el ViewModel cambia la consulta observable de Room.
            monthView.setOnClickListener(v -> viewModel.selectMonth(monthNumber));

            monthsContainer.addView(monthView);
            monthViews.add(monthView);
        }
    }

    //Actualiza el aspecto visual del mes seleccionado.
    // Desplaza automáticamente el selector horizontal para que el mes activo permanezca visible.

    private void updateMonthSelection(YearMonth period) {

        int selectedIndex = period.getMonthValue() - 1;

        for (int index = 0; index < monthViews.size(); index++) {
            monthViews.get(index).setSelected(index == selectedIndex);
        }

        if (selectedIndex < 0 || selectedIndex >= monthViews.size()) {
            return;
        }

        TextView selectedView = monthViews.get(selectedIndex);
        HorizontalScrollView scroll = monthsScroll;

        // Esperar a que Android termine de medir el selector.
        scroll.post(() -> {
            if (getView() == null || monthsScroll != scroll) {
                return;
            }
            int target = selectedView.getLeft()
                    - scroll.getWidth() / 2
                    + selectedView.getWidth() / 2;
            scroll.smoothScrollTo(
                    Math.max(0, target),
                    0
            );
        });
    }

    // ==========================================
    // ACCIONES DE LOS FILTROS
    // ==========================================
    // Configura los botones que permiten cambiar de año o regresar al mes actual.
    private void setupActions(View view) {
        view.findViewById(R.id.btnAttendancePreviousYear).setOnClickListener(v -> viewModel.changeYear(-1));
        view.findViewById(R.id.btnAttendanceNextYear).setOnClickListener(v -> viewModel.changeYear(1));
        view.findViewById(R.id.btnAttendanceCurrentMonth).setOnClickListener(v -> viewModel.selectCurrentMonth());
    }

    // ==========================================
    // OBSERVACIÓN DE DATOS LOCALES
    // ==========================================
    //Observa el periodo seleccionado y el historial almacenado en Room mediante LiveData.
    // No se realizan consultas directas a Firestore desde la interfaz gráfica.
    private void observeData() {
        // Observar cambios en el mes y año seleccionado.
        viewModel.getSelectedMonth().observe(getViewLifecycleOwner(), period -> {
                    if (period == null) return;

                    yearText.setText(String.valueOf(period.getYear()));

                    updateMonthSelection(period);

                    // Evitar mostrar registros del mes anterior mientras Room actualiza la consulta.
                    renderAttendances(viewModel.getAttendances().getValue());

                    recyclerView.scrollToPosition(0);
                }
        );

        // Observar cambios realizados sobre las asistencias.
        viewModel.getAttendances().observe(getViewLifecycleOwner(), this::renderAttendances);
    }

    //Actualiza el historial, el contador mensual, los días distintos y el gráfico circular.
    // Todos los valores se calculan a partir de la misma lista para mantener el resumen y el historial consistentes.
    private void renderAttendances(@Nullable List<Attendance> attendances) {

        YearMonth period = viewModel.getSelectedMonth().getValue();

        if (period == null) return;

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        // Protección adicional si la sesión cambia
        // mientras la pantalla está siendo actualizada.
        if (current == null || !viewModel.getUid().equals(current.getUid())) {
            adapter.submitList(new ArrayList<>());
            totalText.setText("0");
            distinctDaysText.setText("0 días con registros");

            donutView.setAttendanceData(0, period.lengthOfMonth());

            recyclerView.setVisibility(View.GONE);
            emptyView.setVisibility(View.GONE);
            syncStatus.setText("Inicia sesión nuevamente");
            return;
        }

        List<Attendance> visible = new ArrayList<>();

        // Set evita contabilizar dos veces una misma fecha.
        Set<String> distinctDates = new HashSet<>();

        if (attendances != null) {
            for (Attendance attendance : attendances) {

                // Confirmar que el registro corresponde al periodo actualmente seleccionado.
                String date = attendance.getDate();

                if (date == null || !date.startsWith(period.toString() + "-") || !viewModel.getUid().equals(attendance.getUserId())) {
                    continue;
                }
                visible.add(attendance);
                distinctDates.add(date);
            }
        }

        // Room ya entrega los registros ordenados por fecha y hora de forma descendente.
        int total = visible.size();
        int distinctDays = distinctDates.size();

        // Mostrar la cantidad total de asistencias.
        totalText.setText(String.valueOf(total));
        // Mostrar la cantidad de días diferentes.
        distinctDaysText.setText(distinctDays == 1 ? "1 día con registros" : distinctDays + " días con registros");


        donutView.setAttendanceData(distinctDays, period.lengthOfMonth()); // Actualizar el gráfico según los días reales del mes.
        adapter.submitList(visible); // Actualizar los elementos del historial.
        boolean isEmpty = visible.isEmpty(); // Mostrar el estado vacío si no existen registros.

        recyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);

        emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    // ==========================================
    // SINCRONIZACIÓN AUTOMÁTICA
    // ==========================================
    // Configura el controlador que detecta cambios en Firestore y solicita actualizar los registros almacenados en Room.
    private void setupAutoSync(String uid) {

        // Se conserva el constructor original de tres parámetros.
        autoSync = new AttendanceAutoSync(viewModel.getRepository(), uid, (message, offline) -> {
                    if (!isAdded() || getView() == null || syncStatus == null) {
                        return;
                    }
                    syncStatus.setText(message);
                }
        );
    }

    // Iniciar la sincronización cuando la pantalla comienza a estar visible.
    @Override
    public void onStart() {
        super.onStart();
        if (autoSync != null) {
            autoSync.start();
        }
    }

    // Detener la sincronización al abandonar la pantalla, evitando listeners activos innecesariamente.
    @Override
    public void onStop() {
        if (autoSync != null) {autoSync.stop();}
        super.onStop();
    }

    // Liberar las referencias a las vistas cuando Android destruye el layout del Fragment.
    @Override
    public void onDestroyView() {

        if (autoSync != null) {autoSync.stop();
            autoSync = null;
        }

        if (recyclerView != null) {
            recyclerView.setAdapter(null);
        }

        monthViews.clear();

        adapter = null;
        totalText = null;
        distinctDaysText = null;
        yearText = null;
        syncStatus = null;
        donutView = null;
        recyclerView = null;
        emptyView = null;
        monthsContainer = null;
        monthsScroll = null;

        super.onDestroyView();
    }

    // Convierte dimensiones dp a píxeles del dispositivo.
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}