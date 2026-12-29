package ru.automaster.diagnostics;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class ObdParserTest {
    @Test public void decodesPowertrainAndChassisCodes() {
        assertEquals(Arrays.asList("P0133", "C1234"), ObdParser.dtcs("43 01 33 52 34 00 00"));
    }
    @Test public void decodesPendingTroubleCodes() {
        assertEquals(Arrays.asList("P0133"), ObdParser.dtcs("47 01 33 00 00", 0x07));
    }
    @Test public void ignoresEmptyDtcSlots() {
        assertTrue(ObdParser.dtcs("43 00 00 00 00").isEmpty());
    }
    @Test public void parsesRpm() {
        int[] d = ObdParser.pidData("SEARCHING... 410C1AF8", 1, 0x0C, 2);
        assertEquals("1726 об/мин", ObdParser.formatPid(0x0C, d));
    }
    @Test public void parsesCoolantTemperature() {
        int[] d = ObdParser.pidData("41 05 7B", 1, 0x05, 1);
        assertEquals("83 °C", ObdParser.formatPid(0x05, d));
    }
    @Test public void parsesVehicleSpeed() {
        int[] d = ObdParser.pidData("41 0D 3C", 1, 0x0D, 1);
        assertEquals("60 км/ч", ObdParser.formatPid(0x0D, d));
    }
    @Test public void parsesVoltage() {
        int[] d = ObdParser.pidData("41 42 38 34", 1, 0x42, 2);
        assertEquals("14.20 В", ObdParser.formatPid(0x42, d));
    }
    @Test public void detectsSupportedPids() {
        boolean[] supported = ObdParser.supportedPids("41 00 BE 3E B8 13", 0x00);
        assertTrue(supported[0]);
        assertFalse(supported[1]);
    }
    @Test(expected = IllegalArgumentException.class)
    public void rejectsMissingPid() {
        ObdParser.pidData("NO DATA", 1, 0x0C, 2);
    }
}
