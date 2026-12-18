#!/usr/bin/env python3
"""Book de telas: monta um PDF (uma tela por página, 1024x600 em tamanho real) a partir de uma pasta de capturas do
tools/ui_probe_run.py (diagnostics/ui_offline/<rotulo>/), com título legível, caso, alertas da sonda de geometria e um
campo em branco para anotações do usuário. Uso: python tools/screen_book.py diagnostics/ui_offline/book_vc41 [saida.pdf]
[--allow-gaps]. Requer Pillow. Capturas do simulador: sempre marcadas SIMULADO (regra 3).
Portão (auditoria vc41): sonda ausente (probe_counts null) é "NÃO EXECUTADA", nunca "ok"; capturas com SHA idêntico
(ex.: noite × dia) são apontadas na página e no resumo. Com qualquer um dos dois o PDF ainda é gerado, mas a saída é 3
(portão reprovado), salvo --allow-gaps."""
from __future__ import annotations

import json
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

TITLES = {
    "R2-01": "Início · noite · viagem cheia", "R2-02": "Início · layout clássico (comparação)",
    "R2-03": "Início · dia · viagem cheia (cockpit escuro = igual à noite)", "R2-04": "Início · sem viagem",
    "R2-05": "Início · ECO melhor", "R2-06": "Início · ECO na referência", "R2-07": "Início · ECO pior",
    "R2-08": "Início · ECO sem histórico", "R2-09": "Início · ECO marcha lenta", "R2-10": "Início · dados vencidos",
    "R2-11": "Viagens · Diário km/L", "R2-12": "Viagens · Diário L/100 km com barra tocada",
    "R2-13": "Carro · Painel/aba", "R2-14": "Carro · Mais (OBD)", "R2-15": "Mídia", "R2-16": "Ajustes",
    "R2-17": "Status de comandos", "R2-18": "Viagens · Diário L/100 rolado", "R2-19": "Viagens · Diário km/L rolado",
    "R2-20": "Início · ECO forçado bom", "R2-21": "Início · ECO forçado normal", "R2-22": "Início · ECO forçado alto",
    "R2-23": "Início · pior caso (AA ao vivo, 3 dígitos)",
    "R2-24": "Carro · Painel", "R2-25": "Carro · Computador (Trip A/B)", "R2-26": "Navegação", "R2-27": "Apps",
    "R2-28": "Sensores (gráficos)", "R2-29": "Histórico", "R2-30": "Equalizador", "R2-31": "Rádio",
    "R2-32": "Manutenção", "R2-33": "Diagnóstico", "R2-34": "Estacionamento", "R2-35": "Bluetooth",
    "R2-36": "Viagens · Resumo", "R2-37": "Viagens · Gráficos", "R2-38": "Viagens · Lista",
    "R2-39": "Carro · Veículo", "R2-40": "Carro · Mais",
    "UI-01": "Início (tema legado) · dia", "UI-02": "Início (tema legado) · noite", "UI-03": "Android Auto · dia",
    "UI-04": "Android Auto · noite", "UI-05": "Histórico · dia", "UI-06": "Histórico · noite · fonte 1,2x",
    "UI-07": "Ajustes · dia", "UI-08": "Ajustes · noite", "UI-09": "Início · noite · fonte 1,2x",
    "UI-10": "Android Auto · noite · fonte 1,2x", "UI-11": "Android Auto · noite · fonte 1,2x (2)",
    "UI-12": "Histórico · fonte 1,2x", "UI-13": "Ajustes · fonte 1,2x", "UI-14": "Equalizador · fonte 1,2x",
    "UI-15": "Android Auto · fonte 1,2x", "UI-16": "Início · noite (2)", "UI-17": "Histórico · noite (2)",
    "UI-18": "Computador Trip A/B", "UI-19": "Computador Trip A/B · fonte 1,2x", "UI-20": "Início (2)",
    "UI-21": "Caso UI-21", "UI-22": "Caso UI-22",
    "FE-HOME": "Início (clássico)", "FE-BORDO": "Carro (clássico)", "FE-AA-OFF": "Android Auto desligado",
    "FE-MUSIC": "Música", "FE-RADIO": "Rádio", "FE-RADIO-EDIT": "Rádio · edição de favoritos", "FE-APPS": "Apps (clássico)",
    "FE-SETTINGS": "Ajustes (clássico)", "FE-QS": "Controles rápidos",
    # C30: livro de telas da 1.1.0 (telas sem caso, painel do sino, estados novos da Home V3 e chaves desligadas de fábrica)
    "C30-NAVEGAR": "Navegação (apps)", "C30-NAVEGAR-DIA": "Navegação (apps) · dia",
    "C30-APARENCIA": "Aparência (editor de tema)", "C30-APARENCIA-DIA": "Aparência (editor de tema) · dia",
    "C30-ARQUIVOS": "Mídia · Arquivos (player local)", "C30-ARQUIVOS-DIA": "Mídia · Arquivos (player local) · dia",
    "C30-PERFIS": "Perfis", "C30-PERFIS-DIA": "Perfis · dia",
    "C30-VOLANTE": "Diagnóstico · Volante", "C30-VOLANTE-DIA": "Diagnóstico · Volante · dia",
    "C30-CAIXAPRETA": "Diagnóstico · Caixa-preta", "C30-CAIXAPRETA-DIA": "Diagnóstico · Caixa-preta · dia",
    "C30-RAIOX": "Diagnóstico · Raio-X da viagem (com dado)", "C30-RAIOX-DIA": "Diagnóstico · Raio-X da viagem · dia (com dado)",
    "C30-ELETRICA": "Diagnóstico · Saúde elétrica", "C30-ELETRICA-DIA": "Diagnóstico · Saúde elétrica · dia",
    "C30-DADOSBRUTOS": "Carro · Mais · Dados brutos da caixa CAN", "C30-DADOSBRUTOS-DIA": "Carro · Mais · Dados brutos da caixa CAN · dia",
    "C30-ROM": "Carro · Mais · ROM e serviços", "C30-ROM-DIA": "Carro · Mais · ROM e serviços · dia",
    "C30-SIMPAINEL": "Painel de simulação (Eval)", "C30-SIMPAINEL-DIA": "Painel de simulação (Eval) · dia",
    "C30-CALIB": "Carro · Mais · Calibração", "C30-CALIB-DIA": "Carro · Mais · Calibração · dia",
    "C30-CANBOX-OFF": "Carro · Caixa CAN · chave desligada (fábrica)",
    "C30-CANBOX": "Carro · Caixa CAN · ligada, sem fonte",
    "C30-CANBOX-DADOS": "Carro · Caixa CAN · quadros simulados (com um recusado)",
    "C30-CANBOX-DADOS-DIA": "Carro · Caixa CAN · quadros simulados · dia",
    "C30-TANQUE": "Carro · Painel · tanque calculado (sem tanque cheio)",
    "C30-TANQUE-DIA": "Carro · Painel · tanque calculado · dia",
    "C30-NOTIFICACOES": "Painel de notificações",
    "C30-CALLCARD": "Início V3 · cartão de chamada (entrando)",
    "C30-CALLCARD-ATIVA": "Início V3 · cartão de chamada (ativa)",
    "C30-LANES": "Início V3 · AA ao vivo · chegada, total e faixas",
    "C30-COCKPITV3": "Início V3 · mídia de demonstração com capa",
    "C30-ABERTURA": "Início V3 · porta do motorista aberta (alerta)",
}
# Pares com captura idêntica ESPERADA (decisão documentada); outros SHA iguais reprovam o portão.
EXPECTED_IDENTICAL = {
    frozenset({"R2-01-home-v2-noite-cheia", "R2-03-home-v2-dia-cheia"}):
        "Cockpit V2 escuro também de dia (ThemeSpec.cockpitV2: cores dia = noite; escolha do usuário 2026-12-11)",
}
FLAGS = {"small_touch_lt48dp": "toque < 48 dp", "ellipsis_or_overflow": "texto cortado/reticências",
         "outside_1024x600": "fora de 1024x600", "clickable_without_label": "clicável sem rótulo",
         "overlap": "textos/controles sobrepostos"}


def font(size: int, bold: bool = False):
    for name in (("arialbd.ttf" if bold else "arial.ttf"), ("segoeuib.ttf" if bold else "segoeui.ttf")):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


def probe_line(flags) -> tuple[str, bool]:
    """Texto da sonda e se é alerta. None = sonda não rodou/ilegível: NUNCA "ok" (auditoria vc41, item 4)."""
    if flags is None:
        return "sonda: NÃO EXECUTADA", True
    bad = {k: v for k, v in flags.items() if v}
    if not bad:
        return f"sonda: ok ({len(flags)} verificações)", False
    return "sonda: " + ", ".join(f"{FLAGS.get(k, k)} ×{v}" for k, v in bad.items()), True


def audit(cases: list[dict]) -> dict:
    """Lacunas do portão: casos sem sonda e grupos de capturas com SHA-256 idêntico."""
    missing = [c["case"] for c in cases if c.get("probe_counts") is None]
    by_sha: dict[str, list[str]] = {}
    for c in cases:
        if c.get("png_sha256"):
            by_sha.setdefault(c["png_sha256"], []).append(c["case"])
    dups = [sorted(v) for v in by_sha.values() if len(v) > 1]
    expected = [d for d in dups if frozenset(d) in EXPECTED_IDENTICAL]
    return {"probe_missing": missing, "identical_png": [d for d in dups if d not in expected], "identical_expected": expected}


def title_of(case: str) -> str:
    key = case if case in TITLES else "-".join(case.split("-")[:2])
    return TITLES.get(key, case)


def page(png: Path, case: str, n: int, total: int, flags: dict | None, label: str, commit: str,
         same: list[str] | None = None, note: str | None = None) -> Image.Image:
    shot = Image.open(png).convert("RGB")
    W, top, bottom = 1104, 96, 150
    pg = Image.new("RGB", (W, top + shot.height + bottom), "white")
    d = ImageDraw.Draw(pg)
    d.text((40, 22), f"{n:02d}/{total}  {title_of(case)}", fill="#111", font=font(30, True))
    d.text((40, 62), f"caso {case} · {label} · commit {commit} · SIMULADO (AVD API 25, 1024x600 mdpi)", fill="#666", font=font(18))
    pg.paste(shot, (40, top))
    d.rectangle([39, top - 1, 40 + shot.width, top + shot.height], outline="#999")
    y = top + shot.height + 14
    msg, alert = probe_line(flags)
    if same:
        msg += " · captura IDÊNTICA a " + ", ".join(same)
        alert = True
    elif note:
        msg += " · " + note
    d.text((40, y), msg, fill="#B00020" if alert else "#1B7F3B", font=font(20, True))
    d.text((40, y + 36), "Anotações:", fill="#111", font=font(20))
    for i in range(2):
        d.line([(170, y + 58 + i * 34), (W - 40, y + 58 + i * 34)], fill="#BBB", width=1)
    return pg


def main(argv: list[str]) -> int:
    allow_gaps = "--allow-gaps" in argv
    args = [a for a in argv if a != "--allow-gaps"]
    src = Path(args[1]) if len(args) > 1 else Path("diagnostics/ui_offline/book_vc41")
    out = Path(args[2]) if len(args) > 2 else src / ("BOOK_" + src.name + ".pdf")
    man = json.loads((src / "manifest.json").read_text(encoding="utf-8"))
    cases = [c for c in man["cases"] if (src / (c["case"] + ".png")).exists()]
    order = lambda c: (0 if c["case"].startswith("R2") else 1 if c["case"].startswith("FE") else 2, c["case"])
    cases.sort(key=order)
    gaps = audit(cases)
    note: dict[str, str] = {}
    twin = {name: [o for o in grp if o != name] for grp in gaps["identical_png"] for name in grp}
    for grp in gaps["identical_expected"]:
        for name in grp:
            note[name] = "idêntica a " + ", ".join(o for o in grp if o != name) + " (esperado: cockpit escuro dia = noite)"
    pages = [page(src / (c["case"] + ".png"), c["case"], i + 1, len(cases), c.get("probe_counts"), man.get("label", src.name),
                  man.get("commit", "?"), twin.get(c["case"]), note.get(c["case"])) for i, c in enumerate(cases)]
    if not pages:
        print("nenhuma captura em", src)
        return 1
    pages[0].save(out, save_all=True, append_images=pages[1:], resolution=110)
    print(f"{out} · {len(pages)} telas")
    print(f"sonda NÃO EXECUTADA: {len(gaps['probe_missing'])}/{len(cases)}"
          + (": " + ", ".join(gaps["probe_missing"][:8]) + (" ..." if len(gaps["probe_missing"]) > 8 else "") if gaps["probe_missing"] else ""))
    for grp in gaps["identical_expected"]:
        print("capturas idênticas ESPERADAS:", ", ".join(grp), "-", EXPECTED_IDENTICAL[frozenset(grp)])
    for grp in gaps["identical_png"]:
        print("capturas IDÊNTICAS (SHA-256):", ", ".join(grp))
    if (gaps["probe_missing"] or gaps["identical_png"]) and not allow_gaps:
        print("PORTÃO DO BOOK: REPROVADO (use --allow-gaps só para revisão manual)")
        return 3
    return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv))
