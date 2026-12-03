package com.example.gym360.feature.attendances.admin;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.gym360.R;
import com.example.gym360.domain.model.AdminAttendanceItem;
import com.example.gym360.domain.model.Attendance;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

// Adapter del historial administrativo de asistencias.
// Muestra la fecha, hora y estado de sincronización de cada registro y comunica las acciones de edición y eliminación al Fragment.
public final class AdminAttendanceHistoryAdapter extends ListAdapter<AdminAttendanceItem, AdminAttendanceHistoryAdapter.Holder> {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public interface Listener {
        void onEdit(Attendance attendance);
        void onDelete(Attendance attendance);
    }

    private final Listener listener;

    public AdminAttendanceHistoryAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    // Identificar modificaciones en datos y estado de sincronización.
    private static final DiffUtil.ItemCallback<AdminAttendanceItem> DIFF =
            new DiffUtil.ItemCallback<AdminAttendanceItem>() {

                @Override
                public boolean areItemsTheSame(@NonNull AdminAttendanceItem a, @NonNull AdminAttendanceItem b) {
                    return Objects.equals(a.getAttendance().getId(), b.getAttendance().getId());
                }

                @Override
                public boolean areContentsTheSame(@NonNull AdminAttendanceItem a, @NonNull AdminAttendanceItem b) {
                    Attendance first = a.getAttendance();
                    Attendance second = b.getAttendance();

                    return Objects.equals(first.getDate(), second.getDate())
                            && Objects.equals(first.getTime(), second.getTime())
                            && a.isPending() == b.isPending();
                }
            };

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_attendance_history, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AdminAttendanceItem item = getItem(position);
        Attendance attendance = item.getAttendance();

        holder.date.setText(formatDate(attendance.getDate()));

        holder.time.setText(formatTime(attendance.getTime()));

        // Mostrar el aviso únicamente si existen cambios pendientes.
        holder.pending.setVisibility(item.isPending() ? View.VISIBLE : View.GONE);

        holder.edit.setOnClickListener(v -> listener.onEdit(attendance));

        holder.delete.setOnClickListener(v -> listener.onDelete(attendance));
    }

    // Convierte yyyy-MM-dd en dd/MM/yyyy. Solo modifica la presentación, no el almacenamiento.
    public static String formatDate(String value) {
        return LocalDate.parse(value).format(DATE_FORMAT);
    }

    // Convierte HH:mm:ss en formato de 12 horas. Ejemplo: 14:30:00 -> 2:30 p. m.

    public static String formatTime(String value) {
        LocalTime time = LocalTime.parse(value);
        int hour = time.getHour() % 12;
        if (hour == 0) hour = 12;

        return String.format(Locale.US, "%d:%02d %s", hour, time.getMinute(), time.getHour() < 12 ? "a. m." : "p. m.");
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView date;
        final TextView time;
        final TextView pending;
        final TextView edit;
        final TextView delete;

        Holder(@NonNull View view) {
            super(view);
            date = view.findViewById(R.id.tvAdminAttendanceDate);
            time = view.findViewById(R.id.tvAdminAttendanceTime);
            pending = view.findViewById(R.id.tvAdminAttendancePending);
            edit = view.findViewById(R.id.btnEditAdminAttendance);
            delete = view.findViewById(R.id.btnDeleteAdminAttendance);
        }
    }
}
