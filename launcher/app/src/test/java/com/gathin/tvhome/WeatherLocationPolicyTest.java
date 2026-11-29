package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class WeatherLocationPolicyTest {
    @Test public void locationsAtCoordinateBoundariesAreAcceptedButInvalidNumbersAreNot() {
        assertTrue(WeatherLocationPolicy.validCoordinates(90, -180));
        assertTrue(WeatherLocationPolicy.validCoordinates(-90, 180));
        assertFalse(WeatherLocationPolicy.validCoordinates(90.01, 0));
        assertFalse(WeatherLocationPolicy.validCoordinates(0, -180.01));
        assertFalse(WeatherLocationPolicy.validCoordinates(Double.NaN, 0));
        assertFalse(WeatherLocationPolicy.validCoordinates(0, Double.POSITIVE_INFINITY));
    }

    @Test public void differentPlacesAndCoordinatesNeverShareAWeatherCache() {
        String berlin = WeatherLocationPolicy.key(2950159, 52.52437, 13.41053);
        assertNotEquals(berlin, WeatherLocationPolicy.key(2988507, 48.85341, 2.3488));
        assertNotEquals(berlin, WeatherLocationPolicy.key(2950159, 52.5, 13.4));
        assertFalse(WeatherLocationPolicy.sameSelection(berlin, "a", "other", "a"));
        assertTrue(WeatherLocationPolicy.sameSelection(berlin, "a", berlin, "a"));
    }

    @Test public void changingCityAndReturningToItRejectsItsOldInFlightRequest() {
        String firstCity = WeatherLocationPolicy.key(2950159, 52.52437, 13.41053);
        String secondCity = WeatherLocationPolicy.key(2988507, 48.85341, 2.3488);
        assertFalse(WeatherLocationPolicy.sameSelection(firstCity, "request-1", secondCity, "selection-2"));
        assertFalse(WeatherLocationPolicy.sameSelection(firstCity, "request-1", firstCity, "selection-3"));
    }

    @Test public void missingSelectionCannotExposeALegacyOrAnotherCityReading() {
        assertFalse(WeatherLocationPolicy.sameSelection("", "", "", ""));
        assertFalse(WeatherLocationPolicy.sameSelection(null, "old", "city", "new"));
        assertFalse(WeatherLocationPolicy.sameSelection("city", "", "city", ""));
        assertEquals("", WeatherLocationPolicy.key(1, Double.NaN, 0));
    }

    @Test public void searchSupportsLocalizedNamesAndCountryQualifierWithoutControlCharacters() {
        assertEquals("Москва, Россия", WeatherLocationPolicy.query("  Москва,\n Россия  "));
        assertTrue(WeatherLocationPolicy.canSearch("Уфа"));
        assertTrue(WeatherLocationPolicy.canSearch("北京"));
        assertFalse(WeatherLocationPolicy.canSearch("я"));
        assertFalse(WeatherLocationPolicy.canSearch(null));
        assertFalse(WeatherLocationPolicy.canSearch(" \n "));
    }

    @Test public void searchInputIsBoundedBeforeItIsEncodedOrSent() {
        StringBuilder input = new StringBuilder();
        for (int i = 0; i < 300; i++) input.append('a');
        assertEquals(120, WeatherLocationPolicy.query(input.toString()).length());
    }
}
