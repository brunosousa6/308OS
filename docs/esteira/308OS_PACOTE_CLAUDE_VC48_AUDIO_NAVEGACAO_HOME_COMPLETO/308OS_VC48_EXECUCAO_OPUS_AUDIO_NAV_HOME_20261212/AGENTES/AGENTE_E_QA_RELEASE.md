# Agente E — QA, AVD clicável e release

**Modelo:** Claude Haiku para relatórios e organização; Sonnet se necessário para testes instrumentados · **Esforço:** médio.

## Posse

- testes/fixtures de AVD (sem mexer no layout principal);
- relatórios finais e logs;
- ajustes em `tools/ui_probe_run.py` / `scripts/avd_clickable.ps1` **apenas se houver defeito reproduzido**;
- `RELATORIOS/*`.

## Checklist

1. Ler `10_TESTES_AVD_CI_RELEASE.md` completo.
2. Rodar smoke Java de referência, testes JUnit reais e suites do CI com logs e totais concretos.
3. `pwsh scripts/avd_clickable.ps1 -Build` — AVD visível, não `-no-window`, sem tocar HU.
4. Abrir cenários eval, clicar na Home, testar seta/NAV/ECO/AA, sem cenários inventados como reais.
5. `Visual25Instrumentation` + `ui_probe_run.py` com `probe_status=OK` e análise de recortes.
6. Comparar velocidade/título/áudio do AA ao minimizar/dividir, validar correções vc47 da SurfaceView.
7. Matriz de regressão OBD, O-08, CAN, viagens, áudio fontes, ré, chamadas, volume.
8. Coletar SHA-256 de APK `eval` e `launcher` e commit de origem.
9. Anotar gate `PASSOU_SOFTWARE`, `PASSOU_AVD` ou `PASSOU_CAMPO` corretamente. Sem central não aprovar áudio definitivo.
10. Produzir `RELATORIOS/RELATORIO_FINAL_VC48.md` e checklist de instalação, sem dar install ao carro.

## Não assumir

- CI verde = som físico persistente;
- book PNG = AVD entregue clicável;
- evento `onNavigation` = Waze radar;
- candidato APK x86_64 = APK de central ARMv7;
- câmera/ré ou OBD desativados por causa de erro visual.
