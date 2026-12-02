
package com.example.gym360.feature.attendances.list;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.gym360.R;

/**
 * Vista personalizada que dibuja el gráfico circular del resumen mensual de asistencias.
 *
 * Representa la cantidad de días distintos con registros respecto al total de días del mes seleccionado.
 *
 * Utiliza Canvas y Paint, por lo que no requiere dependencias externas para generar el gráfico.
 */
public class AttendanceDonutView extends View {

    // Objetos reutilizados para dibujar el gráfico.
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF circleBounds = new RectF();

    private int attendedDays = 0;
    private int totalDays = 30;

    public AttendanceDonutView(Context context) {
        super(context);
        init();
    }

    public AttendanceDonutView(
            Context context,
            @Nullable AttributeSet attrs
    ) {
        super(context, attrs);
        init();
    }

    public AttendanceDonutView(
            Context context,
            @Nullable AttributeSet attrs,
            int defStyleAttr
    ) {
        super(context, attrs, defStyleAttr);
        init();
    }

    /**
     * Configura los colores, grosor y tipografía del gráfico.
     * Los colores semánticos permiten adaptarlo al modo día y noche.
     */
    private void init() {

        int accent = ContextCompat.getColor(
                getContext(),
                R.color.card_accent
        );

        int textPrimary = ContextCompat.getColor(
                getContext(),
                R.color.text_primary
        );

        int textSecondary = ContextCompat.getColor(
                getContext(),
                R.color.text_secondary
        );

        // Círculo de fondo con una versión tenue del color de acento.
        trackPaint.setStyle(Paint.Style.STROKE);

        trackPaint.setColor(Color.argb(
                45,
                Color.red(accent),
                Color.green(accent),
                Color.blue(accent)
        ));

        // Arco que representa los días con asistencia.
        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeCap(Paint.Cap.ROUND);
        progressPaint.setColor(accent);

        // Configuración de la fuente
        Typeface font = ResourcesCompat.getFont(getContext(), R.font.main_font
        );

        if (font == null) {
            font = Typeface.DEFAULT;
        }

        valuePaint.setTypeface(Typeface.create(font, Typeface.BOLD));

        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setColor(textPrimary);

        labelPaint.setTypeface(font);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(textSecondary);

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        updateContentDescription();
    }

    /**
     * Actualiza los valores del gráfico.
     *
     * El número de días distintos nunca puede superar la cantidad total de días del mes.
     */
    public void setAttendanceData(
            int attendedDays,
            int totalDays
    ) {

        this.totalDays = Math.max(1, totalDays);

        this.attendedDays = Math.max(
                0,
                Math.min(attendedDays, this.totalDays)
        );

        updateContentDescription();

        // Solicita a Android volver a dibujar la vista.
        invalidate();
    }

    /**
     * Dibuja el círculo de fondo, el arco correspondiente
     * a los días registrados y los textos centrales.
     */
    @Override
    protected void onDraw(Canvas canvas) {

        super.onDraw(canvas);

        float width = getWidth() - getPaddingLeft()
                - getPaddingRight();

        float height = getHeight() - getPaddingTop()
                - getPaddingBottom();

        float size = Math.min(width, height);

        if (size <= 0) return;

        float centerX = getPaddingLeft() + width / 2f;
        float centerY = getPaddingTop() + height / 2f;

        float stroke = size * 0.12f;

        trackPaint.setStrokeWidth(stroke);
        progressPaint.setStrokeWidth(stroke);

        float radius = (size - stroke) / 2f - dp(2);

        if (radius <= 0) return;

        // Límites utilizados para dibujar el arco circular.
        circleBounds.set(
                centerX - radius,
                centerY - radius,
                centerX + radius,
                centerY + radius
        );

        // Dibujar el círculo completo de fondo.
        canvas.drawCircle(centerX, centerY, radius, trackPaint);

        // Calcular el ángulo correspondiente a los días registrados.
        float progress = (float) attendedDays / totalDays;

        float sweepAngle = progress * 360f;

        // El arco comienza en la parte superior del círculo.
        if (attendedDays > 0) {
            canvas.drawArc(circleBounds, -90f, sweepAngle, false, progressPaint);
        }

        // Ajustar los textos al tamaño disponible del gráfico.
        valuePaint.setTextSize(Math.min(sp(19), size * 0.18f));

        labelPaint.setTextSize(Math.min(sp(11), size * 0.10f));

        // Texto central: por ejemplo, 3/31.
        canvas.drawText(attendedDays + "/" + totalDays, centerX, centerY, valuePaint);

        canvas.drawText("días", centerX, centerY + size * 0.16f, labelPaint);
    }

    // Descripción utilizada por lectores de pantalla.
    private void updateContentDescription() {
        setContentDescription(
                attendedDays + " días con asistencia de " + totalDays + " días del mes"
        );
    }

    // Conversión de dp a píxeles.
    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    // Conversión de sp a píxeles.
    private float sp(float value) {
        return android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP,
                value, getResources().getDisplayMetrics()
        );
    }
}
