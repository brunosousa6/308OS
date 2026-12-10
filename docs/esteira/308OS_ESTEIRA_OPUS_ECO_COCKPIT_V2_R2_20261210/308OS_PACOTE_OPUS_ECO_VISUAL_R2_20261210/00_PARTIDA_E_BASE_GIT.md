# 00 — Partida, baseline Git e conservação do ambiente

## Base verificada

- Repositório: `brunosousa6/308OS`.
- `BASE_AUDITADA=028eeab548e25737bcb5ff691a912f79da38a029` (commit `release(rom06): ROM 0.6 candidate e45fd9c1 (vc36) generated offline, not authorized for flash`).
- À auditoria, esse era o commit mais recente da `main`. GitHub Actions para esse SHA retornou **success**.
- APK candidato 0.10.0-alpha vc36 e imagem ROM 0.6 existem **localmente na máquina do projeto**, não neste ZIP nem necessariamente no Git. Não reconstruir nem sobrescrever esses artefatos para alterar UI.

## Startup obrigatório — Claude Opus, sem agentes ainda

Comandos ilustrativos, adaptar shell Windows/Git Bash sem inventar paths:

```bash
python .claude/skills/308os-session-recovery/state.py
git status --short
git branch --show-current
git rev-parse HEAD
git fetch origin
git rev-parse origin/main
git cat-file -t 028eeab548e25737bcb5ff691a912f79da38a029
git log --oneline --max-count=12 origin/main
```

1. Ler `CLAUDE.md`, `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md`, `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md` por seções, `ENTREGA_ROM_06/RESUMO_EXECUTIVO.md` e este pacote.
2. Se `HEAD == BASE_AUDITADA`, criar branch de integração `work/cockpit-v2-eco-r2` a partir da base sem alterar arquivos de usuário.
3. Se `origin/main` estiver **adiantada**, comparar `BASE_AUDITADA..origin/main`, verificar colisões de caminhos e só então escolher novo `BASE_EXECUCAO`. Documentar SHA exato; não usar `reset --hard` nem force-push.
4. Se houver `git status` sujo, conservar estado (inventário/diff dos arquivos), escolher branch/worktree sem descartar mudanças. Nunca fazer checkout sobre alterações não preservadas.
5. Reservar o baseline: `git rev-parse HEAD > docs/.../base_execucao.txt` dentro da pasta de evidências da rodada. Um SHA antes da integração e SHA a cada marco.
6. Inventariar espaço `C:` e `F:` antes de AVD/build. O relatório anterior dizia **18 GB em C:** e F com **3,6 GB livres**; são números históricos, medir novamente. Evitar duplicar imagens de ROM para testar só a interface. Limpeza somente após inventário, sem apagar backups/ROM/dryrun automaticamente.

## Política de escrita no Git

- Somente **Opus** faz `git add` seletivo, commit e push; agentes trabalham em arquivos de responsabilidade exclusiva e retornam diffs/resultado. Segue a regra já registrada no `CLAUDE.md`.
- Preferência: branch de integração + **no máximo dois agentes com ownership exclusivo**, commits pequenos feitos por Opus nos marcos. Se necessário, worktrees isoladas criadas por Opus e patches integrados após revisão; não exigir que agentes façam commit.
- Nenhuma substituição de arquivos inteiros sem justificativa; não versionar capturas de dados reais, logs privados, `backups/`, `firmware/builds/`, APKs, chaves, `diagnostics/`, `graphify-out/`.
- Sem nova ROM, nova assinatura, bump de versionCode ou OTA nesta rodada. Novo APK de avaliação offline só se útil para screenshots e testes, com identidade/versão de build auditável; não instalar no carro.
- Commits e push apenas após testes direcionados e revisão de diffs. CI completo deve ser verde no SHA final.

## Incompatibilidades/autorizações

- A regra 4 de `CLAUDE.md` ainda limita Vehicle API à leitura e contrasta com ADR-018 offline. Nesta rodada **somente** VehicleFacts leitura e CMD02 em simulador; não é preciso ampliar permissões nem alterar `CLAUDE.md` para habilitar TX.
- G12 (recovery sem boot) é risco conhecido aceito como *não bloqueador do desenvolvimento* por decisão do usuário. Não apagar seu histórico nem afirmar que recuperação foi comprovada.
- Nunca usar este pacote como autorização para flash, escrita de parâmetros ECU/BSI, travas, luzes, airbag, direção, freios ou comandos reais à Raise.

## Saída da etapa 00

`evidencias/BASE_EXECUCAO.md`: SHA auditado, SHA executado, divergências, status limpo/sujo, resultado do último CI, disco, ferramentas disponíveis, proteção dos artefatos 0.4/0.5/0.6.
