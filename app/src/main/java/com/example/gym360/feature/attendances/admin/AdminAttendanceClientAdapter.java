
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
import com.example.gym360.domain.model.UserProfile;

// Adapter encargado de mostrar el directorio de clientes.
// Cada tarjeta permite consultar las asistencias del cliente o abrir el formulario para registrar una nueva asistencia.
// El Adapter no realiza consultas ni escrituras en la BD.

public final class AdminAttendanceClientAdapter extends
        ListAdapter<UserProfile, AdminAttendanceClientAdapter.Holder> {

    // Comunica las acciones del usuario al Fragment.
    public interface Listener {
        void onViewHistory(UserProfile client);
        void onRegister(UserProfile client);
    }

    private final Listener listener;

    public AdminAttendanceClientAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    // Permite identificar qué clientes cambiaron.
    private static final DiffUtil.ItemCallback<UserProfile> DIFF =
            new DiffUtil.ItemCallback<UserProfile>() {

                @Override
                public boolean areItemsTheSame(@NonNull UserProfile a, @NonNull UserProfile b) {
                    return a.getUid().equals(b.getUid());
                }

                @Override
                public boolean areContentsTheSame(@NonNull UserProfile a, @NonNull UserProfile b) {
                    return a.getFullName().equals(b.getFullName());
                }
            };

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_attendance_client, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        UserProfile client = getItem(position);
        holder.name.setText(client.getFullName());
        holder.uid.setText("UID: " + client.getUid());

        // Notificar al Fragment qué cliente fue seleccionado.
        holder.history.setOnClickListener(v -> listener.onViewHistory(client));

        holder.register.setOnClickListener(v -> listener.onRegister(client));
    }

    // Conserva las referencias de los elementos visuales de cada tarjeta.

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView uid;
        final TextView history;
        final TextView register;

        Holder(@NonNull View view) {

            super(view);

            name = view.findViewById(R.id.tvAttendanceClientName);
            uid = view.findViewById(R.id.tvAttendanceClientUid);
            history = view.findViewById(R.id.btnViewClientAttendances);
            register = view.findViewById(R.id.btnRegisterClientAttendance);
        }
    }
}
