package com.example.debate_v2;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.DatePicker;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DebateUiTest {
    @Test
    public void birthDateCannotBeInTheFuture() {
        try (ActivityScenario<BirthDateActivity> screen = ActivityScenario.launch(BirthDateActivity.class)) {
            screen.onActivity(activity -> {
                DatePicker date = activity.findViewById(R.id.birthDate);
                assertTrue(date.getMaxDate() <= System.currentTimeMillis());
                assertTrue(date.getMaxDate() > System.currentTimeMillis() - 86400000L);
            });
        }
    }

    @Test
    public void reportShowsNamesWhenJudgeIsMissing() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent report = new Intent(context, ResultActivity.class)
                .putExtra("ideaTitle", "Public transit")
                .putExtra("winnerName", "Ada")
                .putExtra("participants", "[{\"firebaseUid\":\"u1\",\"username\":\"Ada\",\"score\":84}]")
                .putExtra("summary", "{\"scores\":{\"u1\":84},\"features\":{\"u1\":{\"word_count\":20}}}");
        try (ActivityScenario<ResultActivity> screen = ActivityScenario.launch(report)) {
            screen.onActivity(activity -> {
                TextView text = activity.findViewById(R.id.summaryText);
                assertTrue(text.getText().toString().contains("Ada"));
                assertTrue(text.getText().toString().contains("84/100"));
            });
        }
    }

    @Test
    public void signUpModeSurvivesRecreationAndCanBeReversed() {
        org.junit.Assume.assumeTrue(null == com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser());
        try (ActivityScenario<SignupActivity> screen = ActivityScenario.launch(SignupActivity.class)) {
            screen.onActivity(activity -> activity.findViewById(R.id.signupLink).performClick());
            screen.recreate();
            screen.onActivity(activity -> {
                View name = activity.findViewById(R.id.nameCard);
                assertEquals(View.VISIBLE, name.getVisibility());
                activity.findViewById(R.id.signupLink).performClick();
                assertEquals(View.GONE, name.getVisibility());
                activity.findViewById(R.id.loginbtn).performClick();
                assertNotNull(((TextView) activity.findViewById(R.id.emailInput)).getError());
            });
        }
    }
}
