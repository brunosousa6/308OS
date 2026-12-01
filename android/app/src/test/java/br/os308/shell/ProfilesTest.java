package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.Greeting;
import br.os308.shell.core.Profiles;

public class ProfilesTest {
    static final class MapStore implements Profiles.Store {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { Object v = m.get(k); return v == null ? d : (String) v; }
        @Override public int getInt(String k, int d) { Object v = m.get(k); return v == null ? d : (Integer) v; }
        @Override public boolean getBool(String k, boolean d) { Object v = m.get(k); return v == null ? d : (Boolean) v; }
        @Override public void putString(String k, String v) { m.put(k, v); }
    }

    @Test public void semPerfisCriaUmPadraoAtivo() {
        Profiles p = new Profiles(new MapStore());
        List<Profiles.Profile> all = p.all();
        assertEquals(1, all.size());
        assertEquals("Motorista", all.get(0).name);
        assertEquals(all.get(0).id, p.active().id);
    }

    @Test public void criarRenomearAtivarEApagar() {
        MapStore st = new MapStore();
        Profiles p = new Profiles(st);
        Profiles.Profile b = p.create("Bruno");
        Profiles.Profile l = p.create("  Loana ");
        assertEquals("Loana", l.name);
        assertEquals(3, p.all().size());
        p.setActive(l.id);
        assertEquals("Loana", new Profiles(st).active().name);     // persiste
        p.rename(b.id, "Bruno S.");
        assertEquals("Bruno S.", p.get(b.id).name);
        assertTrue(p.delete(l.id));
        assertFalse(p.all().contains(l));
        assertTrue(p.active().id != null && !p.active().id.equals(l.id)); // apagar o ativo cai para outro
    }

    @Test public void naoApagaOUltimoPerfilENomeVazioViraPadrao() {
        Profiles p = new Profiles(new MapStore());
        assertFalse(p.delete(p.active().id));
        assertEquals("Perfil 2", p.create("   ").name);
    }

    @Test public void celularVinculadoAchaOPerfilSemDiferencaDeCaixa() {
        Profiles p = new Profiles(new MapStore());
        Profiles.Profile b = p.create("Bruno");
        p.linkPhone(b.id, "aa:bb:cc:dd:ee:ff", "S23");
        assertEquals(b.id, p.findByPhone("AA:BB:CC:DD:EE:FF").id);
        assertEquals(b.id, p.findByPhone("AABBCCDDEEFF").id);           // forma da NWD (sem separador)
        assertEquals("AABBCCDDEEFF", p.get(b.id).phone);
        assertEquals("S23", p.get(b.id).phoneName);
        assertNull(p.findByPhone("11:22:33:44:55:66"));
        assertNull(p.findByPhone(null));
        p.linkPhone(b.id, null, null);
        assertNull(p.findByPhone("AA:BB:CC:DD:EE:FF"));
    }

    @Test public void mesmoCelularNaoFicaEmDoisPerfis() {
        Profiles p = new Profiles(new MapStore());
        Profiles.Profile a = p.create("A"), b = p.create("B");
        p.linkPhone(a.id, "AA:BB:CC:DD:EE:FF", "X");
        p.linkPhone(b.id, "AA:BB:CC:DD:EE:FF", "X");
        assertEquals(b.id, p.findByPhone("AA:BB:CC:DD:EE:FF").id);
        assertNull(p.get(a.id).phone);
    }

    @Test public void idDePerfilApagadoNuncaEhReutilizado() {
        MapStore st = new MapStore();
        Profiles p = new Profiles(st);
        Profiles.Profile l = p.create("Loana");
        st.putString(Profiles.scoped("addr_home", l.id), "Rua X");
        assertTrue(p.delete(l.id));
        Profiles.Profile v = p.create("Visitante");
        assertFalse(v.id.equals(l.id));
        assertNull(st.getString(Profiles.scoped("addr_home", v.id), null));   // não herda dados da Loana
        assertFalse(new Profiles(st).create("Outro").id.equals(l.id));       // nem depois de recarregar
    }

    @Test public void enderecoBluetoothCanonico() {
        assertEquals("1CA135698DC5", br.os308.shell.core.BtAddr.canonical("1c:a1:35:69:8d:c5"));
        assertEquals("1CA135698DC5", br.os308.shell.core.BtAddr.canonical("1CA135698DC5"));
        assertEquals("1C:A1:35:69:8D:C5", br.os308.shell.core.BtAddr.colon("1CA135698DC5"));
        assertTrue(br.os308.shell.core.BtAddr.same("1C:A1:35:69:8D:C5", "1ca135698dc5"));
        assertNull(br.os308.shell.core.BtAddr.canonical("1CA135698DC"));
        assertNull(br.os308.shell.core.BtAddr.canonical("ZZA135698DC5"));
        assertNull(br.os308.shell.core.BtAddr.canonical(null));
        assertFalse(br.os308.shell.core.BtAddr.same(null, null));
    }

    @Test public void chavesPessoaisGanhamPrefixoDoPerfil() {
        assertEquals("u.p7.theme", Profiles.scoped("theme", "p7"));
        assertEquals("u.p7.addr_home", Profiles.scoped("addr_home", "p7"));
        assertEquals("u.p7.eq_b3", Profiles.scoped("eq_b3", "p7"));
        assertEquals("u.p7.radio_presets", Profiles.scoped("radio_presets", "p7"));
        assertEquals("vehicle_source", Profiles.scoped("vehicle_source", "p7"));  // do carro, não da pessoa
        assertEquals("obd_bt_addr", Profiles.scoped("obd_bt_addr", "p7"));
        assertEquals("theme", Profiles.scoped("theme", null));
    }

    @Test public void saudacaoPorHorario() {
        assertEquals("Bom dia, Bruno", Greeting.text("Bruno", 7));
        assertEquals("Boa tarde, Bruno", Greeting.text("Bruno", 12));
        assertEquals("Boa noite, Bruno", Greeting.text("Bruno", 18));
        assertEquals("Boa noite, Bruno", Greeting.text("Bruno", 3));
        assertEquals("Bom dia", Greeting.text(null, 5));
        assertEquals("Bom dia", Greeting.text("  ", 9));
    }
}
