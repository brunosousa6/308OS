# ADR-002 — Ferramentas locais

**Contexto.** Python 3.14 (wheels incertas), Windows sem WSL, disco com cerca de 16 GB livres e central de acesso intermitente e perigoso (shell root).

**Decisão.** Toolkit em Python apenas com a biblioteca padrão (http.server + HTML). Scripts de coleta em PowerShell 7. Toda chamada ADB passa por uma camada única (`Adb308.psm1` / `toolkit/device.py`) com guarda de comandos destrutivos, simulação, dry-run, timeout, retry e redação. Transferência binária por cópia direta do stdout ou por `adb pull`. Os formatos de firmware (sparse, boot.img, IMAGEWTY, ext4) foram reimplementados em Python para não depender de binários de fórum.

**Consequências.** O toolkit roda sem instalar dependências. A guarda existe em duas linguagens e precisa ficar sincronizada (os testes cobrem as duas). O parser IMAGEWTY só foi validado com imagens sintéticas.

**Revisitar quando:** o WSL2 estiver disponível (binwalk, OpenixCard e sunxi-tools nativos) ou houver imagem real para validar os parsers.
