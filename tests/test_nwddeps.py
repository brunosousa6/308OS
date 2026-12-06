"""Testes do grafo de dependências NWD com fixtures SINTÉTICAS (nomes fictícios; não lê diagnostics/ nem firmware/)."""
import tempfile
import unittest
from pathlib import Path

from toolkit import nwddeps

MAN_A = """<?xml version="1.0"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="syn.svc" android:sharedUserId="android.uid.system">
  <permission android:name="syn.permission.PRIV" android:protectionLevel="signature"/>
  <uses-permission android:name="android.permission.INTERNET"/>
  <application android:persistent="true">
    <service android:name=".CoreService"><intent-filter><action android:name="syn.svc.ACTION_CORE"/></intent-filter></service>
    <service android:name=".Hidden" android:exported="false"/>
    <receiver android:name=".Rx"><intent-filter><action android:name="syn.ACTION_PING"/></intent-filter></receiver>
  </application>
</manifest>"""
MAN_B = """<?xml version="1.0"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="syn.ui" android:sharedUserId="android.uid.system">
  <uses-permission android:name="syn.permission.PRIV"/>
  <application><activity android:name=".Main"><intent-filter>
    <action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.HOME"/>
  </intent-filter></activity></application>
</manifest>"""
MAN_C = """<?xml version="1.0"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="syn.opt"><application/></manifest>"""
SRC_B = """package syn.ui;
import syn.svc.IMcu;
public class Main {
  static final String ACTION_CORE = "syn.svc.ACTION_CORE";
  static final String PING = "syn.ACTION_PING";
  void a() {
    bindService(new Intent(ACTION_CORE), conn, 1);
    sendBroadcast(new Intent(PING));
    IMcu m = IMcu.Stub.asInterface(b);
    Object o = ServiceManager.getService("syn_mcu");
    System.loadLibrary("synmcu");
    Intent i = new Intent(); i.setClassName("syn.svc", "syn.svc.Hidden"); startService(i);
    sendBroadcast(new Intent(PING)); // duplicada na linha seguinte
  }
}
"""
SRC_B_VAR = """package syn.ui;
public class V {
  static final String A2 = "syn.svc.ACTION_CORE";
  void a() { Intent it = new Intent(A2); bindService(it, c, 1); }
}
"""
SRC_A = """package syn.svc;
public class CoreService { class Impl extends IMcu.Stub { } void r(){ ServiceManager.addService("syn_mcu", b); } }
"""
RC = """service syn_daemon /system/bin/syn_daemon -c x
    class main
    user root
    oneshot
    disabled
on property:sys.syn=1
    start syn_daemon
# service comentado /x
"""


def mk(root: Path, name: str, manifest: str, srcs: dict):
    d = root / name
    (d / "resources").mkdir(parents=True)
    (d / "resources" / "AndroidManifest.xml").write_text(manifest, encoding="utf-8")
    for fn, txt in srcs.items():
        f = d / "sources" / fn
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(txt, encoding="utf-8")


SRC_FACT = """package syn.fac;
public class Fact {
    public static void saveUnInstallConfig(Context c) {
        String a = "#lista\\r\\n";
        if (!on(c, 4)) { a = "x\\r\\nsyn.opt\\r\\n"; }
    }
    public void other() { String z = "syn.ui"; }
}
"""
MAN_F = """<?xml version="1.0"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="syn.fac"><application/></manifest>"""


class TestVendorUninstall(unittest.TestCase):
    def test_lista_do_fabricante_gera_candidato(self):
        with tempfile.TemporaryDirectory() as td:
            r = Path(td)
            mk(r / "j", "syn.fac", MAN_F, {"syn/fac/Fact.java": SRC_FACT})
            mk(r / "j", "syn.opt", MAN_C, {})
            g, rows = nwddeps.run([str(r / "j")], [], [], [], ["syn.ui"], guard=set())
            ev = [e for e in g.edges if e["type"] == "vendor-uninstall-list"]
            self.assertEqual([e["dst"] for e in ev], ["pkg:syn.opt"])  # syn.ui fica fora da região do método
            self.assertTrue(ev[0]["evidence"].endswith("Fact.java:5"))
            nwddeps.VENDOR_OPTIONAL["syn.opt"] = "teste"
            try:
                rows = {x["package"]: x for x in nwddeps.classify(g, set())}
            finally:
                del nwddeps.VENDOR_OPTIONAL["syn.opt"]
            self.assertEqual(rows["syn.opt"]["categoria"], "candidato a desativar")
            self.assertEqual(rows["syn.opt"]["grau"], "provável")

    def test_dependente_funcional_bloqueia_candidato(self):
        with tempfile.TemporaryDirectory() as td:
            r = Path(td)
            mk(r / "j", "syn.svc", MAN_A, {})
            mk(r / "j", "syn.ui", MAN_B, {"syn/ui/Main.java": SRC_B})
            g, _ = nwddeps.run([str(r / "j")], [], [], [], [], guard=set())
            nwddeps.OPTIONAL_USER_DECLARED["syn.svc"] = "t"
            try:
                row = [x for x in nwddeps.classify(g, set()) if x["package"] == "syn.svc"][0]
            finally:
                del nwddeps.OPTIONAL_USER_DECLARED["syn.svc"]
            self.assertEqual(row["categoria"], "desconhecido (preservar)")


class TestNwdDeps(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.td = tempfile.TemporaryDirectory()
        r = Path(cls.td.name)
        mk(r / "jadx", "syn.svc", MAN_A, {"syn/svc/CoreService.java": SRC_A})
        mk(r / "jadx", "syn.ui", MAN_B, {"syn/ui/Main.java": SRC_B, "syn/ui/V.java": SRC_B_VAR,
                                          "android/support/v4/X.java": 'class X { void f(){ bindService(new Intent("syn.svc.ACTION_CORE")); } }'})
        mk(r / "jadx", "syn.opt", MAN_C, {})
        (r / "rc").mkdir()
        (r / "rc" / "init.rc").write_text(RC, encoding="utf-8")
        (r / "lib").mkdir()
        (r / "lib" / "libsynmcu.so").write_bytes(b"x")
        cls.g, cls.rows = nwddeps.run([str(r / "jadx")], [], [str(r / "rc")], [str(r / "lib")], [], guard={"syn.svc"})
        cls.rev = nwddeps.reverse_index(cls.g)

    @classmethod
    def tearDownClass(cls):
        cls.td.cleanup()

    def edges(self, typ):
        return [e for e in self.g.edges if e["type"] == typ]

    def test_manifest_exports_and_uid(self):
        n = self.g.nodes
        self.assertTrue(n["cmp:syn.svc/syn.svc.CoreService"]["exported"])
        self.assertFalse(n["cmp:syn.svc/syn.svc.Hidden"]["exported"])
        self.assertTrue(n["pkg:syn.ui"]["home"])
        self.assertEqual(len(self.edges("shares-uid")), 2)
        self.assertTrue(any(e["src"] == "pkg:syn.ui" and e["dst"] == "perm:syn.permission.PRIV" for e in self.edges("uses-permission")))

    def test_bind_confirmado_com_constante(self):
        b = [e for e in self.edges("binds") if e["src"] == "pkg:syn.ui" and e["dst"].endswith("CoreService")]
        self.assertTrue(any(e["grau"] == "confirmado" for e in b))
        self.assertTrue(all("Main.java:" in e["evidence"] for e in b if e["grau"] == "confirmado"))

    def test_bind_via_variavel_e_provavel(self):
        b = [e for e in self.edges("binds") if "V.java" in e["evidence"]]
        self.assertTrue(b)
        self.assertEqual(b[0]["grau"], "provável")

    def test_pacote_support_ignorado(self):
        self.assertFalse(any("android/support" in e["evidence"] for e in self.g.edges))

    def test_broadcast_para_receiver(self):
        e = [x for x in self.edges("broadcast-to") if x["src"] == "pkg:syn.ui"]
        self.assertTrue(e and e[0]["dst"] == "cmp:syn.svc/syn.svc.Rx")

    def test_explicit_component(self):
        e = [x for x in self.edges("starts") if x["src"] == "pkg:syn.ui" and x["via"] == "componente explícito"]
        self.assertTrue(e and e[0]["dst"].endswith("Hidden") and e[0]["grau"] == "confirmado")

    def test_binder_e_servicemanager(self):
        self.assertTrue(self.edges("implements-iface") and self.edges("uses-iface"))
        self.assertTrue(any(e["src"] == "pkg:syn.ui" and e["dst"] == "pkg:syn.svc" and e["grau"] == "provável" for e in self.edges("binder-iface-dep")))
        self.assertTrue(any(e["dst"] == "pkg:syn.svc" for e in self.edges("servicemanager-dep")))

    def test_lib_nativa(self):
        n = self.g.nodes["lib:libsynmcu.so"]
        self.assertTrue(n["present_in_rom"])
        self.assertTrue(self.edges("loads-lib"))

    def test_init_rc(self):
        n = self.g.nodes["init:syn_daemon"]
        self.assertEqual((n["cls"], n["oneshot"], n["disabled"], n["user"]), ("main", True, True, "root"))
        self.assertTrue(any("sys.syn=1" in t for t in n["triggers"]))
        self.assertNotIn("init:comentado", self.g.nodes)

    def test_reverse_quem_depende(self):
        r = self.rev["pkg:syn.svc"]
        self.assertTrue({"pkg:syn.ui"} <= {x["from"] for x in r})

    def test_classificacao(self):
        c = {r["package"]: r for r in self.rows}
        self.assertEqual(c["syn.svc"]["categoria"], "função protegida")
        self.assertEqual(c["syn.opt"]["categoria"], "desconhecido (preservar)")
        self.assertIn("syn.ui", c["syn.svc"]["dependentes"])

    def test_candidato_so_com_declaracao_e_zero_dependentes(self):
        g = nwddeps.build_graph([], [], [], {"com.android.chrome", "x.y"})
        rows = {r["package"]: r for r in nwddeps.classify(g, set())}
        self.assertEqual(rows["com.android.chrome"]["categoria"], "candidato a desativar")
        self.assertEqual(rows["x.y"]["categoria"], "desconhecido (preservar)")
        self.assertEqual(nwddeps.classify(g, {"com.android.launcher"})[0]["categoria"] in nwddeps.CATS, True)

    def test_home_contingencia_nunca_remover(self):
        g = nwddeps.build_graph([], [], [], {"com.android.launcher"})
        r = [x for x in nwddeps.classify(g, {"com.android.launcher"}) if x["package"] == "com.android.launcher"][0]
        self.assertEqual((r["categoria"], r["risco"]), ("essencial", "crítico"))

    def test_saidas(self):
        j = nwddeps.to_json(self.g, self.rows)
        self.assertEqual(j["summary"]["nodes"], len(j["nodes"]))
        md = nwddeps.to_markdown(self.g, self.rows)
        self.assertIn("Quem depende de X", md)
        self.assertIn("`syn.svc`", md)


if __name__ == "__main__":
    unittest.main()
