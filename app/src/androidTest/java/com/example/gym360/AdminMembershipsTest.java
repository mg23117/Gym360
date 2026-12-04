package com.example.gym360;

import android.os.SystemClock;
import android.content.Context;

import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;

import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.feature.home.AdminDashboardActivity;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import java.util.concurrent.TimeUnit;
import java.util.UUID;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AdminMembershipsTest {

    private static final String ADMIN_UID =
            "rLkMru24cwezEIhJ9cSs0kQl9Ji1";

    private static final String PLAN_ID =
            "03a24481-84d8-4cd0-a4c8-6eda947a7f3d";

    private static final String PLAN_NAME =
            "Plan Integracion QA";

    private static final String EDIT_PLAN_ID =
            "32a7cefc-a17a-4a81-bca8-8549735d2428";

    private static final String EDIT_OLD_NAME =
            "Plan Edicion QA";

    private static final String EDIT_NEW_NAME =
            "Plan Edicion QA Actualizado";

    private static final long TIMEOUT_MS = 15000;

    private ActivityScenario<AdminDashboardActivity> scenario;

    // ============================================
    // PREPARACIÓN
    // ============================================

    @Before
    public void setUp() {

        // Evitar ejecutar el test sin configurar los datos.
        assertNotEquals(
                "Configura el UID del administrador",
                "UID_DEL_ADMINISTRADOR",
                ADMIN_UID
        );

        assertNotEquals(
                "Configura el UUID de la membresía",
                "UUID_DE_LA_MEMBRESIA",
                PLAN_ID
        );

        // Verificar que existe una sesión autenticada.
        FirebaseUser user = FirebaseAuth
                .getInstance()
                .getCurrentUser();

        assertNotNull(
                "Debes iniciar sesión como administrador",
                user
        );

        // Evitar realizar operaciones desde otra cuenta.
        assertEquals(
                "La sesión no corresponde al administrador de pruebas",
                ADMIN_UID,
                user.getUid()
        );

        // Iniciar el panel administrativo.
        scenario = ActivityScenario.launch(
                AdminDashboardActivity.class
        );

        abrirGestionMembresias();
    }

    // ============================================
    // TC-017: ELIMINAR MEMBRESÍA
    // ============================================

    @Test
    public void TC017_eliminarMembresia() throws Exception {

        // 1. Buscar exclusivamente por UUID.
        buscarMembresia(PLAN_ID);

        // 2. Verificar que existe exactamente un registro.
        esperarHasta(
                "La membresía de prueba no apareció",
                () -> {

                    verificarCantidadResultados(1);

                    onView(allOf(
                            withId(R.id.tvMembershipName),
                            withText(PLAN_NAME)
                    )).check(matches(isDisplayed()));

                    onView(allOf(
                            withId(R.id.tvMembershipId),
                            withText("ID: " + PLAN_ID)
                    )).check(matches(isDisplayed()));
                }
        );

        // 3. Presionar Eliminar en la tarjeta correcta.
        onView(allOf(
                withId(R.id.btnDeleteMembership),
                isDescendantOfA(allOf(
                        isAssignableFrom(MaterialCardView.class),
                        hasDescendant(allOf(
                                withId(R.id.tvMembershipId),
                                withText("ID: " + PLAN_ID)
                        ))
                ))
        )).perform(click());

        // 4. Verificar el título del diálogo.
        onView(withText("Eliminar membresía"))
                .inRoot(isDialog())
                .check(matches(isDisplayed()));

        // 5. Verificar el mensaje de confirmación.
        onView(withText(
                "Se ocultará el plan y se eliminará " +
                        "remotamente cuando vuelva la conexión. " +
                        "Las compras anteriores permanecen registradas."
        ))
                .inRoot(isDialog())
                .check(matches(isDisplayed()));

        // 6. Confirmar la eliminación.
        onView(allOf(
                withId(android.R.id.button1),
                withText("Eliminar")
        ))
                .inRoot(isDialog())
                .perform(click());

        // 7. Esperar la actualización de Room,
        // LiveData y ListAdapter.
        esperarHasta(
                "La membresía continúa apareciendo después de eliminarla",
                () -> {

                    // El buscador debe conservar el UUID.
                    onView(withId(R.id.etSearchMembership))
                            .check(matches(withText(PLAN_ID)));

                    // El RecyclerView debe quedar vacío.
                    verificarCantidadResultados(0);

                    // La interfaz debe mostrar el estado vacío.
                    onView(withId(R.id.tvMembershipEmpty))
                            .check(matches(isDisplayed()));

                    // El registro eliminado ya no debe existir
                    // en la jerarquía de vistas.
                    onView(allOf(
                            withId(R.id.tvMembershipId),
                            withText("ID: " + PLAN_ID)
                    )).check(doesNotExist());
                }
        );

        esperarEliminacionSincronizada(PLAN_ID);
    }

    @Test
    public void TC015_rechazarCamposInvalidos() throws Exception {

        // Obtener el estado inicial de ambas bases.
        Set<String> initialLocalIds = obtenerIdsLocales();
        Set<String> initialRemoteIds = obtenerIdsRemotos();

        // Nombre de prueba identificable.
        String testName = "Plan Invalido TC015";

        String nameError =
                "Nombre entre 1 y 100 caracteres";

        String durationError =
                "En días: 1 o 15. En meses: entero mayor a 0";

        String priceError =
                "Precio USD válido, máximo 2 decimales";

        // ESCENARIO 1:
        // Duración y precio vacíos.
        verificarFormularioInvalido(
                "Duracion y precio vacios",
                testName,
                false,
                "",
                "",
                R.id.etMembershipDuration,
                durationError
        );

        // ESCENARIO 2:
        // Precio vacío con duración válida.
        verificarFormularioInvalido(
                "Precio vacio",
                testName,
                false,
                "1",
                "",
                R.id.etMembershipPrice,
                priceError
        );

        // ESCENARIO 3:
        // Nombre vacío.
        verificarFormularioInvalido(
                "Nombre vacio",
                "",
                false,
                "1",
                "25",
                R.id.etMembershipName,
                nameError
        );

        // ESCENARIO 4:
        // Duración de cero meses.
        verificarFormularioInvalido(
                "Duracion de cero meses",
                testName,
                false,
                "0",
                "25",
                R.id.etMembershipDuration,
                durationError
        );

        // ESCENARIO 5:
        // Duración en días no permitida.
        verificarFormularioInvalido(
                "Duracion de dos dias",
                testName,
                true,
                "2",
                "25",
                R.id.etMembershipDuration,
                durationError
        );

        // ESCENARIO 6:
        // Precio con más de dos decimales.
        verificarFormularioInvalido(
                "Precio con tres decimales",
                testName,
                false,
                "1",
                "25.999",
                R.id.etMembershipPrice,
                priceError
        );

        // ESCENARIO 7:
        // Precio superior al máximo.
        verificarFormularioInvalido(
                "Precio superior al maximo",
                testName,
                false,
                "1",
                "500001",
                R.id.etMembershipPrice,
                priceError
        );

        // Comprobar que no existe un plan con el nombre de prueba.
        buscarMembresia(testName);

        esperarHasta(
                "Se encontro una membresia invalida en el listado",
                () -> {
                    verificarCantidadResultados(0);

                    onView(withId(R.id.tvMembershipEmpty))
                            .check(matches(isDisplayed()));
                }
        );

        // Comprobar que no se crearon nuevos registros.
        Set<String> finalLocalIds = obtenerIdsLocales();
        Set<String> finalRemoteIds = obtenerIdsRemotos();

        assertEquals(
                "Los identificadores de Room fueron modificados",
                initialLocalIds,
                finalLocalIds
        );

        assertEquals(
                "Los identificadores de Firestore fueron modificados",
                initialRemoteIds,
                finalRemoteIds
        );

        android.util.Log.i(
                "Gym360Espresso",
                "TC-015 APROBADO | 7 escenarios rechazados"
                        + " | Room inicial: " + initialLocalIds.size()
                        + " | Room final: " + finalLocalIds.size()
                        + " | Firestore inicial: " + initialRemoteIds.size()
                        + " | Firestore final: " + finalRemoteIds.size()
        );
    }

    @Test
    public void TC014_crearMembresiaValida() throws Exception {

        // 1. Generar un nombre único para esta ejecución.
        String planName = "Plan Creacion QA TC014 "
                + UUID.randomUUID().toString().substring(0, 8);

        // 2. Obtener el estado inicial de las bases.
        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database = AppDatabase.getInstance(context);

        assertEquals(
                "Existen cambios pendientes de sincronizacion",
                0,
                database.membershipDao().getPendingCount()
        );

        Set<String> initialLocalIds = obtenerIdsLocales();
        Set<String> initialRemoteIds = obtenerIdsRemotos();

        assertEquals(
                "El catalogo inicial no esta sincronizado",
                initialLocalIds,
                initialRemoteIds
        );

        android.util.Log.i(
                "Gym360Espresso",
                "TC-014 | Plan de prueba: " + planName
                        + " | Room inicial: "
                        + initialLocalIds.size()
                        + " | Firestore inicial: "
                        + initialRemoteIds.size()
        );

        // 3. Verificar que el plan todavía no existe.
        buscarMembresia(planName);

        esperarHasta(
                "El nombre de prueba ya existe",
                () -> {
                    verificarCantidadResultados(0);

                    onView(withId(R.id.tvMembershipEmpty))
                            .check(matches(isDisplayed()));
                }
        );

        // 4. Abrir el formulario de creación.
        onView(withId(R.id.fabAddMembership))
                .perform(click());

        onView(withId(R.id.tvMembershipDialogTitle))
                .inRoot(isDialog())
                .check(matches(withText("Nueva membresía")));

        // 5. Introducir el nombre.
        onView(withId(R.id.etMembershipName))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText(planName),
                        closeSoftKeyboard()
                )
                .check(matches(withText(planName)));

        // 6. Seleccionar la duración en días.
        onView(withId(R.id.rbDurationDays))
                .inRoot(isDialog())
                .perform(scrollTo(), click())
                .check(matches(isChecked()));

        // 7. Introducir una duración válida de un día.
        onView(withId(R.id.etMembershipDuration))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText("1"),
                        closeSoftKeyboard()
                )
                .check(matches(withText("1")));

        // 8. Introducir el precio.
        onView(withId(R.id.etMembershipPrice))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText("5.75"),
                        closeSoftKeyboard()
                )
                .check(matches(withText("5.75")));

        // 9. Introducir los beneficios.
        onView(withId(R.id.etMembershipBenefits))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText("Acceso a maquinas, Cardio"),
                        closeSoftKeyboard()
                );

        // 10. Confirmar la creación.
        onView(allOf(
                withId(android.R.id.button1),
                withText("Crear")
        ))
                .inRoot(isDialog())
                .perform(click());

        // 11. Esperar la aparición de la membresía.
        esperarHasta(
                "La membresia creada no aparecio correctamente",
                () -> {

                    // El formulario debe haberse cerrado.
                    onView(withId(R.id.tvMembershipDialogTitle))
                            .check(doesNotExist());

                    // Solo debe existir un resultado de búsqueda.
                    verificarCantidadResultados(1);

                    // Verificar el nombre.
                    onView(allOf(
                            withId(R.id.tvMembershipName),
                            withText(planName)
                    )).check(matches(isDisplayed()));

                    // Verificar el precio.
                    onView(allOf(
                            withId(R.id.tvMembershipPrice),
                            withText("$5.75")
                    )).check(matches(isDisplayed()));

                    // Verificar la duración.
                    onView(allOf(
                            withId(R.id.tvMembershipDuration),
                            withText("Duración: 1 día")
                    )).check(matches(isDisplayed()));

                    // Verificar los beneficios.
                    onView(allOf(
                            withId(R.id.tvMembershipBenefits),
                            withText(
                                    "• Acceso a maquinas\n" +
                                            "• Cardio"
                            )
                    )).check(matches(isDisplayed()));
                }
        );

        // 12. Verificar la creación sincronizada.
        String generatedId = esperarCreacionSincronizada(
                planName,
                initialLocalIds
        );

        // 13. Comprobar que la interfaz muestra el mismo UUID.
        onView(allOf(
                withId(R.id.tvMembershipId),
                withText("ID: " + generatedId)
        )).check(matches(isDisplayed()));

        android.util.Log.i(
                "Gym360Espresso",
                "TC-014 APROBADO"
                        + " | Nombre: " + planName
                        + " | UUID: " + generatedId
                        + " | Room y Firestore consistentes"
        );
    }

    // ============================================
    // MÉTODOS AUXILIARES REUTILIZABLES
    // ============================================

    private void abrirGestionMembresias() {

        // Abrir el Drawer sin depender de su animación.
        scenario.onActivity(activity -> {

            DrawerLayout drawer =
                    activity.findViewById(R.id.drawerLayout);

            NavigationView navigation =
                    activity.findViewById(R.id.navigationView);

            drawer.openDrawer(navigation, false);
        });

        // Seleccionar la opción real del menú.
        onView(withId(R.id.nav_memberships))
                .perform(click());

        // Esperar a que se cargue el Fragment.
        esperarHasta(
                "No se pudo abrir Gestión de Membresías",
                () -> onView(withId(R.id.etSearchMembership))
                        .check(matches(isDisplayed()))
        );
    }

    private void esperarEliminacionSincronizada(String membershipId)
            throws Exception {

        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database = AppDatabase.getInstance(context);

        FirebaseFirestore firestore =
                FirebaseFirestore.getInstance();

        long deadline = SystemClock.elapsedRealtime() + 90000;

        boolean localExists = true;
        boolean remoteExists = true;

        String localStatus = "DESCONOCIDO";

        do {

            // Consultar directamente Firestore, no su caché.
            DocumentSnapshot remoteDocument = Tasks.await(
                    firestore.collection("memberships")
                            .document(membershipId)
                            .get(Source.SERVER),
                    10,
                    TimeUnit.SECONDS
            );

            remoteExists = remoteDocument.exists();

            // Consultar directamente Room.
            var localMembership = database.membershipDao()
                    .getMembershipById(membershipId);

            localExists = localMembership != null;

            localStatus = localExists
                    ? localMembership.getSyncStatus()
                    : "ELIMINADO";

            android.util.Log.d(
                    "Gym360Espresso",
                    "Room existe: " + localExists
                            + " | Estado local: " + localStatus
                            + " | Firestore existe: " + remoteExists
            );

            // La prueba continúa únicamente cuando ambos
            // registros hayan desaparecido.
            if (!localExists && !remoteExists) {
                return;
            }

            SystemClock.sleep(1000);

        } while (SystemClock.elapsedRealtime() < deadline);

        fail(
                "No se completó la eliminación sincronizada. "
                        + "Room existe: " + localExists
                        + ", estado local: " + localStatus
                        + ", Firestore existe: " + remoteExists
        );
    }

    private void esperarEdicionSincronizada(
            String membershipId,
            long initialRevision
    ) throws Exception {

        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database = AppDatabase.getInstance(context);

        FirebaseFirestore firestore =
                FirebaseFirestore.getInstance();

        java.util.List<String> expectedBenefits =
                java.util.Arrays.asList(
                        "Acceso completo",
                        "Cardio",
                        "Asesoria personalizada"
                );

        long deadline = SystemClock.elapsedRealtime() + 90000;

        boolean localCorrect = false;
        boolean remoteCorrect = false;

        do {

            // Consultar Firestore directamente.
            DocumentSnapshot remote = Tasks.await(
                    firestore.collection("memberships")
                            .document(membershipId)
                            .get(Source.SERVER),
                    10,
                    TimeUnit.SECONDS
            );

            // Consultar Room directamente.
            var local = database.membershipDao()
                    .getMembershipById(membershipId);

            // Verificar los datos locales.
            localCorrect = local != null
                    && membershipId.equals(local.getId())
                    && EDIT_NEW_NAME.equals(local.getName())
                    && Math.abs(local.getPrice() - 28.50) < 0.001
                    && local.getDurationMonths() == 0
                    && local.getDurationDays() == 15
                    && expectedBenefits.equals(local.getBenefits())
                    && "SYNCED".equals(local.getSyncStatus())
                    && local.getLocalRevision()
                    == initialRevision + 1;

            // Verificar los datos remotos.
            Double remotePrice = remote.getDouble("price");

            remoteCorrect = remote.exists()
                    && !remote.getMetadata().hasPendingWrites()
                    && membershipId.equals(remote.getId())
                    && membershipId.equals(remote.getString("id"))
                    && EDIT_NEW_NAME.equals(remote.getString("name"))
                    && remotePrice != null
                    && Math.abs(remotePrice - 28.50) < 0.001
                    && Long.valueOf(0L).equals(
                    remote.getLong("durationMonths")
            )
                    && Long.valueOf(15L).equals(
                    remote.getLong("durationDays")
            )
                    && expectedBenefits.equals(
                    remote.get("benefits")
            );

            android.util.Log.d(
                    "Gym360Espresso",
                    "TC-016 | Room correcto: " + localCorrect
                            + " | Firestore correcto: " + remoteCorrect
                            + " | Estado: "
                            + (local == null
                            ? "NO EXISTE"
                            : local.getSyncStatus())
                            + " | Revisión: "
                            + (local == null
                            ? "N/A"
                            : local.getLocalRevision())
            );

            // Finalizar únicamente cuando ambas bases
            // reflejen los datos esperados.
            if (localCorrect && remoteCorrect) {
                return;
            }

            SystemClock.sleep(1000);

        } while (SystemClock.elapsedRealtime() < deadline);

        fail(
                "No se completó la edición sincronizada. "
                        + "Room correcto: " + localCorrect
                        + ", Firestore correcto: " + remoteCorrect
        );
    }

    private void buscarMembresia(String query) {

        onView(withId(R.id.etSearchMembership))
                .perform(
                        replaceText(query),
                        closeSoftKeyboard()
                );
    }

    private void verificarCantidadResultados(int expected) {

        onView(withId(R.id.recyclerMemberships))
                .check((view, noViewFoundException) -> {

                    if (noViewFoundException != null) {
                        throw noViewFoundException;
                    }

                    assertTrue(
                            "La vista debe ser un RecyclerView",
                            view instanceof RecyclerView
                    );

                    RecyclerView recycler = (RecyclerView) view;

                    assertNotNull(
                            "El RecyclerView no tiene Adapter",
                            recycler.getAdapter()
                    );

                    assertEquals(
                            "Cantidad incorrecta de membresías",
                            expected,
                            recycler.getAdapter().getItemCount()
                    );
                });
    }

    private void esperarHasta(
            String failureMessage,
            Runnable assertion
    ) {

        long deadline =
                SystemClock.elapsedRealtime() + TIMEOUT_MS;

        Throwable lastError = null;

        do {
            try {
                assertion.run();
                return;

            } catch (
                    AssertionError |
                    NoMatchingViewException error
            ) {
                lastError = error;
            }

            SystemClock.sleep(200);

        } while (SystemClock.elapsedRealtime() < deadline);

        throw new AssertionError(
                failureMessage,
                lastError
        );
    }

    // ============================================
    // LIBERACIÓN DE RECURSOS
    // ============================================

    @After
    public void tearDown() {

        if (scenario != null) {
            scenario.close();
        }
    }

    @Test
    public void TC016_editarMembresia() throws Exception {

        // 1. Verificar que se configuró el UUID.
        assertNotEquals(
                "Configura el UUID de TC-016",
                "UUID_DE_PLAN_EDICION",
                EDIT_PLAN_ID
        );

        // 2. Obtener la revisión inicial desde Room.
        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database = AppDatabase.getInstance(context);

        var initial = database.membershipDao()
                .getMembershipById(EDIT_PLAN_ID);

        assertNotNull(
                "La membresía de prueba no existe en Room",
                initial
        );

        assertEquals("SYNCED", initial.getSyncStatus());
        assertEquals(EDIT_OLD_NAME, initial.getName());
        assertEquals(20.0, initial.getPrice(), 0.001);
        assertEquals(1, initial.getDurationMonths());
        assertEquals(0, initial.getDurationDays());

        long initialRevision = initial.getLocalRevision();

        // 3. Buscar la membresía por su UUID.
        buscarMembresia(EDIT_PLAN_ID);

        esperarHasta(
                "La membresía inicial no apareció",
                () -> {
                    verificarCantidadResultados(1);

                    onView(allOf(
                            withId(R.id.tvMembershipName),
                            withText(EDIT_OLD_NAME)
                    )).check(matches(isDisplayed()));

                    onView(allOf(
                            withId(R.id.tvMembershipId),
                            withText("ID: " + EDIT_PLAN_ID)
                    )).check(matches(isDisplayed()));
                }
        );

        // 4. Presionar Editar en la tarjeta correcta.
        onView(allOf(
                withId(R.id.btnEditMembership),
                isDescendantOfA(allOf(
                        isAssignableFrom(MaterialCardView.class),
                        hasDescendant(allOf(
                                withId(R.id.tvMembershipId),
                                withText("ID: " + EDIT_PLAN_ID)
                        ))
                ))
        )).perform(click());

        // 5. Verificar el formulario de edición.
        onView(withId(R.id.tvMembershipDialogTitle))
                .inRoot(isDialog())
                .check(matches(withText("Editar membresía")));

        onView(withId(R.id.etMembershipName))
                .check(matches(withText(EDIT_OLD_NAME)));

        onView(withId(R.id.rbDurationMonths))
                .check(matches(isChecked()));

        onView(withId(R.id.etMembershipDuration))
                .check(matches(withText("1")));

        // 6. Modificar el nombre.
        onView(withId(R.id.etMembershipName))
                .perform(
                        scrollTo(),
                        replaceText(EDIT_NEW_NAME),
                        closeSoftKeyboard()
                );

        // 7. Cambiar la duración de meses a días.
        onView(withId(R.id.rbDurationDays))
                .perform(scrollTo(), click());

        onView(withId(R.id.rbDurationDays))
                .check(matches(isChecked()));

        onView(withId(R.id.etMembershipDuration))
                .perform(
                        scrollTo(),
                        replaceText("15"),
                        closeSoftKeyboard()
                );

        // 8. Modificar el precio.
        onView(withId(R.id.etMembershipPrice))
                .perform(
                        scrollTo(),
                        replaceText("28.50"),
                        closeSoftKeyboard()
                );

        // 9. Modificar los beneficios.
        onView(withId(R.id.etMembershipBenefits))
                .perform(
                        scrollTo(),
                        replaceText(
                                "Acceso completo, Cardio, " +
                                        "Asesoria personalizada"
                        ),
                        closeSoftKeyboard()
                );

        // 10. Guardar la edición.
        onView(allOf(
                withId(android.R.id.button1),
                withText("Editar")
        ))
                .inRoot(isDialog())
                .perform(click());

        // 11. Esperar la actualización del listado.
        esperarHasta(
                "La membresía no mostró los datos actualizados",
                () -> {

                    onView(withId(R.id.tvMembershipDialogTitle))
                            .check(doesNotExist());

                    verificarCantidadResultados(1);

                    onView(allOf(
                            withId(R.id.tvMembershipName),
                            withText(EDIT_NEW_NAME)
                    )).check(matches(isDisplayed()));

                    onView(allOf(
                            withId(R.id.tvMembershipPrice),
                            withText("$28.50")
                    )).check(matches(isDisplayed()));

                    onView(allOf(
                            withId(R.id.tvMembershipDuration),
                            withText("Duración: 15 días")
                    )).check(matches(isDisplayed()));

                    onView(allOf(
                            withId(R.id.tvMembershipBenefits),
                            withText(
                                    "• Acceso completo\n" +
                                            "• Cardio\n" +
                                            "• Asesoria personalizada"
                            )
                    )).check(matches(isDisplayed()));

                    // El identificador no debe cambiar.
                    onView(allOf(
                            withId(R.id.tvMembershipId),
                            withText("ID: " + EDIT_PLAN_ID)
                    )).check(matches(isDisplayed()));
                }
        );

        // 12. Verificar Room y Firestore antes de finalizar.
        esperarEdicionSincronizada(
                EDIT_PLAN_ID,
                initialRevision
        );
    }

    private void verificarFormularioInvalido(
            String scenarioName,
            String name,
            boolean useDays,
            String duration,
            String price,
            int expectedErrorField,
            String expectedErrorMessage
    ) {

        android.util.Log.i(
                "Gym360Espresso",
                "TC-015 | Ejecutando: " + scenarioName
        );

        // 1. Abrir el formulario de creación.
        onView(withId(R.id.fabAddMembership))
                .perform(click());

        onView(withId(R.id.tvMembershipDialogTitle))
                .inRoot(isDialog())
                .check(matches(withText("Nueva membresía")));

        // 2. Introducir el nombre.
        onView(withId(R.id.etMembershipName))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText(name),
                        closeSoftKeyboard()
                );

        // 3. Seleccionar la unidad de duración.
        int radioId = useDays
                ? R.id.rbDurationDays
                : R.id.rbDurationMonths;

        onView(withId(radioId))
                .inRoot(isDialog())
                .perform(scrollTo(), click());

        // 4. Introducir la duración.
        onView(withId(R.id.etMembershipDuration))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText(duration),
                        closeSoftKeyboard()
                )
                .check(matches(withText(duration)));

        // 5. Introducir el precio.
        onView(withId(R.id.etMembershipPrice))
                .inRoot(isDialog())
                .perform(
                        scrollTo(),
                        replaceText(price),
                        closeSoftKeyboard()
                )
                .check(matches(withText(price)));

        // 6. Intentar crear la membresía.
        onView(allOf(
                withId(android.R.id.button1),
                withText("Crear")
        ))
                .inRoot(isDialog())
                .perform(click());

        // 7. Verificar que el formulario continúa abierto.
        onView(withId(R.id.tvMembershipDialogTitle))
                .inRoot(isDialog())
                .check(matches(isDisplayed()));

        // 8. Verificar el mensaje de error exacto.
        onView(withId(expectedErrorField))
                .inRoot(isDialog())
                .check(matches(
                        hasErrorText(expectedErrorMessage)
                ));

        android.util.Log.i(
                "Gym360Espresso",
                "TC-015 | APROBADO: " + scenarioName
                        + " | Error: " + expectedErrorMessage
        );

        // 9. Cerrar el formulario para aislar el escenario.
        onView(allOf(
                withId(android.R.id.button2),
                withText("Cancelar")
        ))
                .inRoot(isDialog())
                .perform(click());

        // 10. Verificar que se cerró el formulario.
        onView(withId(R.id.tvMembershipDialogTitle))
                .check(doesNotExist());
    }

    private Set<String> obtenerIdsLocales() {

        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database =
                AppDatabase.getInstance(context);

        Set<String> ids = new HashSet<>();

        for (var membership : database.membershipDao()
                .getAllVisibleMemberships()) {

            ids.add(membership.getId());
        }

        return ids;
    }

    private Set<String> obtenerIdsRemotos() throws Exception {

        QuerySnapshot snapshot = Tasks.await(
                FirebaseFirestore.getInstance()
                        .collection("memberships")
                        .get(Source.SERVER),
                10,
                TimeUnit.SECONDS
        );

        Set<String> ids = new HashSet<>();

        for (QueryDocumentSnapshot document : snapshot) {
            ids.add(document.getId());
        }

        return ids;
    }

    private String esperarCreacionSincronizada(
            String planName,
            Set<String> initialIds
    ) throws Exception {

        Context context = InstrumentationRegistry
                .getInstrumentation()
                .getTargetContext();

        AppDatabase database = AppDatabase.getInstance(context);

        FirebaseFirestore firestore =
                FirebaseFirestore.getInstance();

        List<String> expectedBenefits = Arrays.asList(
                "Acceso a maquinas",
                "Cardio"
        );

        long deadline = SystemClock.elapsedRealtime() + 90000;

        boolean localCorrect = false;
        boolean remoteCorrect = false;

        do {

            // Consultar los identificadores actuales en Room.
            Set<String> currentLocalIds = obtenerIdsLocales();

            // Identificar los registros nuevos.
            Set<String> newIds = new HashSet<>(currentLocalIds);
            newIds.removeAll(initialIds);

            // Debe existir exactamente un nuevo registro.
            if (newIds.size() == 1
                    && currentLocalIds.containsAll(initialIds)) {

                String generatedId = newIds.iterator().next();

                // Consultar el nuevo registro local.
                var local = database.membershipDao()
                        .getMembershipById(generatedId);

                // Verificar todos los datos en Room.
                localCorrect = local != null
                        && generatedId.equals(local.getId())
                        && planName.equals(local.getName())
                        && Math.abs(local.getPrice() - 5.75) < 0.001
                        && local.getDurationMonths() == 0
                        && local.getDurationDays() == 1
                        && expectedBenefits.equals(local.getBenefits())
                        && local.getLocalRevision() == 1
                        && "SYNCED".equals(local.getSyncStatus());

                // Consultar Firestore directamente.
                DocumentSnapshot remote = Tasks.await(
                        firestore.collection("memberships")
                                .document(generatedId)
                                .get(Source.SERVER),
                        10,
                        TimeUnit.SECONDS
                );

                Double remotePrice = remote.getDouble("price");

                Set<String> currentRemoteIds = obtenerIdsRemotos();

                Set<String> expectedIds = new HashSet<>(initialIds);
                expectedIds.add(generatedId);

                // Verificar todos los datos en Firestore.
                remoteCorrect = remote.exists()
                        && !remote.getMetadata().hasPendingWrites()
                        && generatedId.equals(remote.getId())
                        && generatedId.equals(remote.getString("id"))
                        && planName.equals(remote.getString("name"))
                        && remotePrice != null
                        && Math.abs(remotePrice - 5.75) < 0.001
                        && Long.valueOf(0L).equals(
                        remote.getLong("durationMonths")
                )
                        && Long.valueOf(1L).equals(
                        remote.getLong("durationDays")
                )
                        && expectedBenefits.equals(
                        remote.get("benefits")
                )
                        && expectedIds.equals(currentRemoteIds);

                android.util.Log.d(
                        "Gym360Espresso",
                        "TC-014 | UUID: " + generatedId
                                + " | Room correcto: " + localCorrect
                                + " | Firestore correcto: " + remoteCorrect
                                + " | Estado: "
                                + (local == null
                                ? "NO EXISTE"
                                : local.getSyncStatus())
                                + " | Revision: "
                                + (local == null
                                ? "N/A"
                                : local.getLocalRevision())
                                + " | Room total: "
                                + currentLocalIds.size()
                                + " | Firestore total: "
                                + currentRemoteIds.size()
                );

                // Finalizar únicamente si todo es correcto.
                if (localCorrect && remoteCorrect) {
                    return generatedId;
                }

            } else {

                localCorrect = false;
                remoteCorrect = false;

                android.util.Log.d(
                        "Gym360Espresso",
                        "TC-014 | Registros nuevos encontrados: "
                                + newIds.size()
                );
            }

            SystemClock.sleep(1000);

        } while (SystemClock.elapsedRealtime() < deadline);

        throw new AssertionError(
                "No se completo correctamente la creacion. "
                        + "Room correcto: " + localCorrect
                        + ", Firestore correcto: " + remoteCorrect
        );
    }
}

