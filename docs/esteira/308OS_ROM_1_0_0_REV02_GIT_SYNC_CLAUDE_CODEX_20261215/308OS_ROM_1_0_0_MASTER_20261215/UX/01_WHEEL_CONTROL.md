> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Wireframe funcional — Wheel Control, 1024x600

```text
+----------------------------------------------------------------------------+
| 308OS       VOLANTE   [Principal] [Aprender] [Diagnostico]      Fonte: AA  |
+------------------------+----------------------------------+----------------+
| CONTROLADOR PEUGEOT    | MAPA DE FUNCOES                  | ULTIMOS EVENTOS|
| + / -                  | Avancar   5/2  -> AA   OK         | 12:21:08 NEXT  |
| NEXT / PREV            | Voltar    6/2  -> AA   OK         | 5/2 AA 1x      |
| PLAY / PAUSE           | Play      7/2  -> AA   OK         | NWD observou   |
| PHONE / MODE / VOZ     | Volume    NWD  -> NWD  Nativo    | AA confirmou   |
| [Aprender tecla]       | Mode      ?    -> Investigar     | 12:21:06 ...   |
|                        | [Editar] [Voltar padrao]         | [Exportar]     |
+------------------------+----------------------------------+----------------+
| [1 clique -> 1 acao]  [Fonte conhecida]  [Sem duplo envio]    [Voltar]     |
+----------------------------------------------------------------------------+
```

Designer: local acento azul, code monospaced no diagnostico, botoes com 48dp, nomes grandes. Estados `OBSERVANDO`, `AGUARDANDO_TOQUE`, `CAPTURADO`, `ASSOCIADO`, `NAO_CAPTURAVEL`, `CONFLITO_DE_DESTINO`, `TESTE_FISICO_OK`. 'Pressao longa' fica em `NAO_SUPORTADO` ate capturar flag de MCU ou eventos distintos. Mostrar provenance FIELD vs REPLAY. Wizard trava ao dirigir. Visual deve parecer parte do 308OS (Cockpit V3), nao uma ferramenta de debug generica.
