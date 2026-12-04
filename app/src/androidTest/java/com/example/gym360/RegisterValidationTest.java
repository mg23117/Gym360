
package com.example.gym360;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.example.gym360.feature.auth.RegisterActivity;
import com.google.android.material.textfield.TextInputLayout;

import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.withId;

import static org.junit.Assert.assertNotNull;

@RunWith(AndroidJUnit4.class)
public class RegisterValidationTest {

    @Rule
    public ActivityScenarioRule<RegisterActivity> rule =
            new ActivityScenarioRule<>(RegisterActivity.class);

    // TC-002: Registro con correo inválido
    @Test
    public void TC002_correoInvalido() {

        onView(withId(R.id.etFullName))
                .perform(replaceText("Usuario Prueba"));

        onView(withId(R.id.etEmailRegister))
                .perform(replaceText("correo-invalido"));

        onView(withId(R.id.etPasswordRegister))
                .perform(replaceText("Prueba1234"));

        onView(withId(R.id.etConfirmPassword))
                .perform(replaceText("Prueba1234"),
                        closeSoftKeyboard());

        onView(withId(R.id.btnRegister))
                .perform(click());

        onView(withId(R.id.tilEmailRegister))
                .check(matches(hasError(
                        "Ingrese un correo electrónico válido"
                )));
    }

    // TC-003: Contraseña menor de 8 caracteres
    @Test
    public void TC003_passwordInvalida() {

        onView(withId(R.id.etFullName))
                .perform(replaceText("Usuario Prueba"));

        onView(withId(R.id.etEmailRegister))
                .perform(replaceText(
                        "prueba.nueva@example.com"));

        onView(withId(R.id.etPasswordRegister))
                .perform(replaceText("Abc1234"));

        onView(withId(R.id.etConfirmPassword))
                .perform(replaceText("Abc1234"),
                        closeSoftKeyboard());

        onView(withId(R.id.btnRegister))
                .perform(click());

        onView(withId(R.id.tilPasswordRegister))
                .check(matches(hasError(
                        "Mínimo 8 caracteres, letras y números"
                )));
    }

    // Verifica los mensajes de TextInputLayout
    private static Matcher<View> hasError(
            String expectedError) {

        return new TypeSafeMatcher<View>() {

            @Override
            protected boolean matchesSafely(View view) {

                if (!(view instanceof TextInputLayout)) {
                    return false;
                }

                TextInputLayout layout =
                        (TextInputLayout) view;

                CharSequence error = layout.getError();

                return error != null &&
                        expectedError.contentEquals(error);
            }

            @Override
            public void describeTo(Description description) {
                description.appendText(
                        "TextInputLayout con error: "
                                + expectedError
                );
            }
        };
    }
}
