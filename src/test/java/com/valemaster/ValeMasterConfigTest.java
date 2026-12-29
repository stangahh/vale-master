package com.valemaster;

import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import org.junit.Test;

public class ValeMasterConfigTest {
    /** RuneLite reads settings through a proxy outside this package, which fails on hidden types. */
    @Test
    public void settingTypesArePublic() {
        for (Method method : ValeMasterConfig.class.getDeclaredMethods()) {
            Class<?> type = method.getReturnType();
            assertTrue(type.getName(), type.isPrimitive() || Modifier.isPublic(type.getModifiers()));
        }
    }
}
