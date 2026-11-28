package com.cloume.maps.view;
import org.junit.Test;
import static org.junit.Assert.*;
import com.google.gson.Gson;

public class BridgeScriptTest {
    @Test public void quotesAndNewlinesRemainData() {
        String input = "');danger();//\n中文";
        String script = BridgeScript.call("updateInput", input);
        assertEquals(input, new Gson().fromJson(script.substring(12, script.length()-1), String.class));
        assertFalse(script.contains("\n"));
    }
    @Test public void eventNamesAreQuoted() {
        String event = "');danger();//";
        assertTrue(BridgeScript.emit(event, "{}").contains(new Gson().toJson(event) + ", {}"));
    }
    @Test public void nullIsSerializedAsNull() { assertEquals("updateInput(null)", BridgeScript.call("updateInput", null)); }
}
