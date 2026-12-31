package com.valemaster;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.inject.Guice;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

public class DialogOverlayTest {
    private static Widget icon(String action, Rectangle bounds) {
        Widget icon = mock(Widget.class);
        when(icon.getActions()).thenReturn(new String[] {action});
        when(icon.getBounds()).thenReturn(bounds);
        return icon;
    }

    @Test
    public void auburnvaleIsOutlinedOnTheFlightMapOnlyWhenTheRouteFliesThere() {
        Client client = mock(Client.class);
        ValeMasterPlugin plugin = mock(ValeMasterPlugin.class);
        Rectangle auburnvale = new Rectangle(1, 1, 5, 5);
        Rectangle other = new Rectangle(20, 20, 5, 5);
        Widget map = mock(Widget.class);
        Widget[] icons = {icon("Aldarin", other), icon("Auburnvale", auburnvale)};
        when(map.getDynamicChildren()).thenReturn(icons);
        when(client.getWidget(anyInt())).thenReturn(null);
        when(client.getWidget(InterfaceID.QuetzalwhistleMenu.ICONS)).thenReturn(map);
        DialogOverlay overlay = new DialogOverlay();
        Guice.createInjector(binder -> {
                    binder.bind(Client.class).toInstance(client);
                    binder.bind(ValeMasterPlugin.class).toProvider(() -> plugin);
                    binder.bind(ValeMasterConfig.class).toInstance(mock(ValeMasterConfig.class));
                })
                .injectMembers(overlay);
        Graphics2D graphics = mock(Graphics2D.class);

        overlay.flight(graphics, false);
        verify(graphics, never()).draw(auburnvale);

        overlay.flight(graphics, true);
        verify(graphics).draw(auburnvale);
        verify(graphics, never()).draw(other);
    }
}
