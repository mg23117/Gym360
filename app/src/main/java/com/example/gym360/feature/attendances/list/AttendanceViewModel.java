
package com.example.gym360.feature.attendances.list;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.repository.AttendanceRepositoryImpl;
import com.example.gym360.domain.model.Attendance;
import com.example.gym360.domain.repository.AttendanceRepository;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/**
 * ViewModel encargado de gestionar el estado de la pantalla de asistencias del cliente.
 *
 * Conserva el mes y año seleccionados, proporciona las asistencias correspondientes y evita que el Fragment consulte directamente Room o Firestore.
 */
public class AttendanceViewModel extends ViewModel {

    // Zona horaria oficial utilizada por el gimnasio.
    private static final ZoneId GYM_ZONE = ZoneId.of("America/El_Salvador");

    private final AttendanceRepository repository;
    private final String uid;

    // Periodo seleccionado por el usuario.
    private final MutableLiveData<YearMonth> selectedMonth =
            new MutableLiveData<>();

    // Historial observable correspondiente al periodo seleccionado.
    private final LiveData<List<Attendance>> attendances;

    public AttendanceViewModel(AttendanceRepository repository, String uid) {
        this.repository = repository;
        this.uid = uid;

        // Al abrir el módulo se selecciona el mes actual.
        selectedMonth.setValue(YearMonth.now(GYM_ZONE));

        // Cambiar automáticamente la consulta de Room
        // cuando el usuario selecciona otro mes o año.
        attendances = Transformations.switchMap(
                selectedMonth,
                period -> repository.observeMonthlyAttendances(uid, period.getYear(), period.getMonthValue()
                )
        );
    }

    // ==========================================
    // DATOS OBSERVABLES
    // ==========================================

    public LiveData<YearMonth> getSelectedMonth() {
        return selectedMonth;
    }

    public LiveData<List<Attendance>> getAttendances() {
        return attendances;
    }

    public AttendanceRepository getRepository() {
        return repository;
    }

    public String getUid() {
        return uid;
    }

    // ==========================================
    // FILTROS DE MES Y AÑO
    // ==========================================

    /**
     * Cambia el mes conservando el año seleccionado.
     * Los meses se representan mediante números del 1 al 12.
     */
    public void selectMonth(int month) {

        YearMonth current = selectedMonth.getValue();

        if (current == null || month < 1 || month > 12) {
            return;
        }

        if (current.getMonthValue() == month) {
            return;
        }

        selectedMonth.setValue(
                YearMonth.of(current.getYear(), month)
        );
    }

    /**
     * Cambia el año sin modificar el mes seleccionado.
     * delta = -1 para el año anterior y 1 para el siguiente.
     */
    public void changeYear(int delta) {

        YearMonth current = selectedMonth.getValue();

        if (current == null) return;

        long newYear = (long) current.getYear() + delta;

        // Mantener el periodo dentro del formato de fechas
        // yyyy-MM-dd utilizado por la base de datos.
        if (newYear < 1 || newYear > 9999) return;

        selectedMonth.setValue(YearMonth.of((int) newYear, current.getMonthValue()));
    }

    /**
     * Restablece los filtros al mes y año actuales del gimnasio.
     */
    public void selectCurrentMonth() {
        selectedMonth.setValue(YearMonth.now(GYM_ZONE));
    }

    // ==========================================
    // FACTORY DEL VIEWMODEL
    // ==========================================

    //Factory encargada de proporcionar las dependencias necesarias para construir el ViewModel.
    public static class Factory implements ViewModelProvider.Factory {

        private final Context context;
        private final String uid;

        public Factory(Context context, String uid) {
            this.context = context.getApplicationContext();
            this.uid = uid;
        }

        @NonNull
        @Override
        @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(
                @NonNull Class<T> modelClass
        ) {

            if (!modelClass.isAssignableFrom(AttendanceViewModel.class)) {
                throw new IllegalArgumentException(
                        "ViewModel desconocido"
                );
            }

            AttendanceRepository repository =
                    new AttendanceRepositoryImpl(context, AppDatabase.getInstance(context).attendanceDao());
            return (T) new AttendanceViewModel(repository, uid);
        }
    }
}
