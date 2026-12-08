# FE-00: baseline do frontend antes das mudanças

| Item | Valor |
|---|---|
| Commit do app | `3ee5c86` (código do app inalterado; só androidTest e ferramentas novas) |
| APK Eval (`-Pemu`, só laboratório) | sha256 `812f4087260385e563e5e74b7a025a13a1b19687cdb37972563e3e359ee91763` |
| Dispositivo | {'api': '25', 'resolution': '1024x600', 'density': '160'}. **Somente** o AVD `os308_t3_71` (`emulator-5554`); nenhuma conexão com a central |
| Data | 2026-12-08T14:35:24 |
| Dados | Fixtures do Eval com selo SIMULADO. Nada aqui é dado real do carro |
| PNGs e JSON da sonda | `diagnostics/ui_offline/before/` (fora do Git). Manifesto: `diagnostics/ui_offline/before/manifest.json` |
| Reprodução | `python tools/ui_probe_run.py` (ver `--help`). Usa `Visual25Instrumentation -e probe 1` |

## IDs: harness × pacote
Os IDs `UI-01..22` do harness (`Visual25Instrumentation`) **não** são os UI-01..17 da matriz do pacote, e não devem ser confundidos.
- Os casos novos desta entrega usam o prefixo `FE-`.
- A correspondência com a matriz do pacote está em `RESULTADOS.md`.
- Os casos FE são: FE-HOME, FE-HOME-DAY, FE-BORDO, FE-AA-OFF, FE-MUSIC, FE-RADIO, FE-APPS, FE-SETTINGS e FE-QS.
- O Launcher tem uma captura avulsa, `LAUNCHER-HOME.png`, sem sonda (o runner só existe no Eval).

## Sonda de geometria (`VisualProbe`)
A sonda conta quatro coisas:
- clicáveis visíveis com menos de 48 dp;
- TextView com elipse ou texto maior que a view;
- views fora de 1024×600 (ignora o conteúdo de ScrollView);
- clicáveis sem texto e sem `contentDescription`.

| Caso | Status | Luma | <48dp | Elipse | Fora | Sem rótulo | PNG |
|---|---|---:|---:|---:|---:|---:|---|
| UI-01 | OK | 213 | 0 | 1 | 0 | 6 | `7b71714020db` |
| UI-02 | OK | 47 | 0 | 1 | 0 | 6 | `84ae08021922` |
| UI-03 | OK | 133 | 0 | 0 | 1 | 3 | `5e655cf8a18a` |
| UI-04 | OK | 38 | 0 | 0 | 1 | 3 | `e5186dd3c1d2` |
| UI-05 | OK | 228 | 0 | 0 | 0 | 3 | `eef38e2249a3` |
| UI-06 | OK | 45 | 0 | 0 | 0 | 3 | `5e1100e065a7` |
| UI-07 | OK | 223 | 0 | 0 | 0 | 3 | `bc9dd7c5b858` |
| UI-08 | OK | 38 | 0 | 0 | 0 | 3 | `cc6770d4386e` |
| UI-09 | OK | 47 | 0 | 0 | 0 | 3 | `a4a8053be3a7` |
| UI-10 | OK | 39 | 0 | 0 | 1 | 3 | `f62df386ffea` |
| UI-11 | OK | 39 | 0 | 0 | 1 | 3 | `ae2955c6a2d8` |
| UI-12 | OK | 232 | 0 | 0 | 0 | 3 | `3e6ad4092423` |
| UI-13 | OK | 222 | 0 | 0 | 0 | 3 | `62ee64431f26` |
| UI-14 | OK | 217 | 0 | 0 | 0 | 3 | `da94442d7035` |
| UI-15 | OK | 37 | 0 | 0 | 1 | 0 | `1bc1c3ce3c7d` |
| UI-16 | OK | 48 | 0 | 0 | 0 | 3 | `4436b3ade0cf` |
| UI-17 | OK | 38 | 0 | 0 | 0 | 3 | `3ecadd55cec2` |
| UI-18 | OK | 222 | 0 | 0 | 0 | 3 | `885af971e119` |
| UI-19 | OK | 221 | 0 | 0 | 0 | 3 | `bc3e41883262` |
| UI-20 | OK | 214 | 0 | 2 | 0 | 6 | `581e72e46dc2` |
| UI-21 | OK | 39 | 0 | 0 | 1 | 3 | `59d770b053d5` |
| UI-22 | OK | 226 | 1 | 0 | 0 | 6 | `559856e1918f` |
| FE-HOME | OK | 47 | 0 | 1 | 0 | 6 | `6b9770a69173` |
| FE-HOME-DAY | OK | 213 | 0 | 1 | 0 | 6 | `8901d3f8e291` |
| FE-BORDO | OK | 37 | 0 | 0 | 0 | 3 | `c55ccc11d440` |
| FE-AA-OFF | OK | 51 | 0 | 0 | 0 | 3 | `1060710e3e25` |
| FE-MUSIC | OK | 52 | 1 | 0 | 0 | 6 | `7db08c7fa3b5` |
| FE-RADIO | OK | 37 | 0 | 0 | 0 | 3 | `3a9995ea9271` |
| FE-APPS | OK | 45 | 0 | 0 | 0 | 3 | `5bca75144323` |
| FE-SETTINGS | OK | 38 | 0 | 0 | 0 | 3 | `1c9ddf86757d` |
| FE-QS | OK | 22 | 0 | 1 | 0 | 6 | `178dc41be29a` |
| LAUNCHER-HOME | OK | 49 | - | - | - | - | `560e4517c49e` |

## Defeitos evidenciados (medidos, não suposições)
1. **FE-MUSIC:** o botão "Abrir app NWD" está colapsado em 112×4 dp.
2. **UI-22 (Dividido):** o botão "Layout" tem 150×44 dp, abaixo de 48 dp.
3. **Home (UI-01/02/20, FE-HOME, FE-HOME-DAY, FE-QS):** o status do card AA, "Conectando · Nenhum telefone USB encontr…", é cortado (182×32 dp).
4. **UI-20:** o rótulo de atalho "Manutenção" é cortado.
5. **Barra superior, em todas as telas:** sino, Rápidas e Ajustes são ImageView de 64×64 sem `contentDescription`. A Home tem mais 3 ícones sem rótulo.
6. **AaSurfaceView 1280×720 fora da tela (UI-03/04/10/11/15/21):** é a superfície do motor, maior que a tela. Esperado e fora do escopo (proibido mexer).

## Suspeitas do pacote refutadas ou ajustadas
- **"Favoritos do Rádio com 46 dp":** não procede para os favoritos, que têm 84 dp (`RadioScreen.java:234/246`).
  - Os controles de gerenciamento (Renomear, Remover, ◀, ▶, OK) têm 46 dp (`RadioScreen.java:90-94`). Eles só aparecem com um favorito selecionado, e a baseline não cobre esse estado. Fica como FE-11.

## Suítes antes da mudança
É o gate V6 em `05e3063` (árvore de código idêntica à de `3ee5c86`):
- Python 710 OK;
- pwsh 193/0;
- JVM 1412/1412, aaengine 80, audiodsp 30;
- lint e assemble OK.

O gate será refeito no fechamento (FE-21), com o nwdsim incluído.
