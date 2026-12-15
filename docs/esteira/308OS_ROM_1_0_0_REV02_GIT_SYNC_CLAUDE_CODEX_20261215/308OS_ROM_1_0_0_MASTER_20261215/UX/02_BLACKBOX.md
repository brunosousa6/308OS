> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Wireframe funcional — 308 Black Box

```text
+-----------------------------------------------------------------------------+
| 308OS  CAIXA-PRETA          Buffer 05:00    Disco 7.3/10 MB     [Exportar] |
+------------------------+----------------------------------+-----------------+
| [Registrar problema]   | ULTIMOS 5 MINUTOS              | INCIDENTE        |
| BT    OK / OBD STALE   | ---- audio restore 12:02 ----- | Trava SPP        |
| AA    CONECTADO        | ---- phone SPP 12:03:01 ------ | src: GOC         |
| CAN   112ms / LIVE    | ---- OBD ultimo PID 12:03:02 -- | estado: gravando|
| AUDIO NWD CONFIRMADO  | ---- key duplicated 12:03:04 - | [Salvar arquivo]|
| [Registrar BT agora]   | [Fonte][Filtro][Detalhe]       | [Diagnosticar]  |
+------------------------+----------------------------------+-----------------+
| Ultima coleta: 7 eventos perdidos por limite / nenhuma falha de disco       |
+-----------------------------------------------------------------------------+
```

Toque no incidente -> tela com cronologia antes/depois e sugestao de causa com grau de evidencia. Proibir nome de rua, dados de contato, musicas e endereco MAC em export sem opt-in. Nenhum overlay sobre camera de re. Botao no menu principal sem ser um modal invasivo.
