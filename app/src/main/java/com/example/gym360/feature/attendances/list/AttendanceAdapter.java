
package com.example.gym360.feature.attendances.list;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gym360.R;
import com.example.gym360.domain.model.Attendance;

import java.util.List;
import java.util.Objects;

/**
 * Adapter encargado de mostrar el historial de asistencias del cliente dentro de un RecyclerView.
 *
 * Utiliza ListAdapter y DiffUtil para actualizar únicamente los elementos que hayan cambiado.
 *
 * Cada elemento muestra el día de la semana, número del día y hora de entrada al gimnasio.
 */
public class AttendanceAdapter
        extends ListAdapter<Attendance, AttendanceAdapter.Holder> {

    /**
     * Compara los elementos anteriores con los nuevos.
     * Permite detectar inserciones, modificaciones y eliminaciones.
     */
    private static final DiffUtil.ItemCallback<Attendance> DIFF =
            new DiffUtil.ItemCallback<Attendance>() {

                @Override
                public boolean areItemsTheSame(@NonNull Attendance oldItem, @NonNull Attendance newItem) {

                    // El UUID identifica de manera única cada asistencia.
                    return Objects.equals(oldItem.getId(), newItem.getId());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Attendance oldItem, @NonNull Attendance newItem) {

                    // Detectar modificaciones realizadas
                    // sobre una asistencia existente.
                    return Objects.equals(oldItem.getUserId(),
                            newItem.getUserId()
                    ) && Objects.equals(
                            oldItem.getDate(),
                            newItem.getDate()
                    ) && Objects.equals(
                            oldItem.getTime(),
                            newItem.getTime()
                    );
                }
            };

    public AttendanceAdapter() {
        super(DIFF);
    }

    /**
     * Infla el layout XML utilizado por cada elemento del historial.
     */
    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_attendance, parent, false);

        return new Holder(view);
    }

    /**
     * Asigna los datos de una asistencia a su tarjeta.
     */
    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {

        Attendance attendance = getItem(position);

        // Utilizar los formatos definidos en el modelo de dominio.
        holder.day.setText(attendance.getDayOfWeekLabel());

        holder.dayNumber.setText(attendance.getDayOfMonthLabel());

        holder.time.setText(attendance.getFormattedTime());

        // Ocultar la línea inferior en la última asistencia.
        holder.connector.setVisibility(
                position == getItemCount() - 1
                        ? View.GONE
                        : View.VISIBLE
        );
    }

    /**
     * Actualiza los conectores cuando cambia el último elemento.
     *
     * Esto evita que una tarjeta conserve incorrectamente la
     * apariencia de último elemento después de insertar o
     * eliminar asistencias.
     */
    @Override
    public void onCurrentListChanged(@NonNull List<Attendance> previousList, @NonNull List<Attendance> currentList) {

        super.onCurrentListChanged(previousList, currentList);

        if (!previousList.isEmpty()) {

            String previousLastId = previousList
                    .get(previousList.size() - 1)
                    .getId();

            for (int i = 0; i < currentList.size(); i++) {

                if (Objects.equals(
                        previousLastId,
                        currentList.get(i).getId())) {

                    notifyItemChanged(i);
                    break;
                }
            }
        }

        if (!currentList.isEmpty()) {
            notifyItemChanged(currentList.size() - 1);
        }
    }

    /**
     * ViewHolder que conserva las referencias de las vistas
     * de cada asistencia para reutilizarlas eficientemente.
     */
    static class Holder extends RecyclerView.ViewHolder {

        final TextView day;
        final TextView dayNumber;
        final TextView time;
        final View connector;

        Holder(@NonNull View view) {

            super(view);

            day = view.findViewById(R.id.tvAttendanceDay);

            dayNumber = view.findViewById(R.id.tvAttendanceDayNumber);

            time = view.findViewById(R.id.tvAttendanceTime);

            connector = view.findViewById(R.id.attendanceTimelineConnector);
        }
    }
}
