REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C01 — CI: test_rom100_delta independente do firmware local
Problema: no GitHub Actions `tests/test_rom100_delta.py::TestPerfil100::test_accepted_by_09_guard` falha com
"guarda 1.0: nativeexp: original nao encontrado ... imagem" porque `rom/rom100_delta.py: problems_100()` confere bytes do firmware original, que não está no Git (proprietário).
Objetivo: CI reprodutível SEM enfraquecer a verificação.
Pista: a mensagem nasce em rom/nativeexp_approval.py:211 (via G.guard em problems_100). Veja como outros testes (ex.: tests/test_*nativeexp*) já pulam quando o original está ausente e siga o mesmo padrão.
Fazer:
1. Em rom/rom100_delta.py, separar em problems_100(r, require_original=True): quando o original não existir em disco, a mensagem de "original nao encontrado" só entra se require_original=True. Mantenha todas as demais checagens.
2. Em tests/test_rom100_delta.py: test_accepted_by_09_guard passa require_original=False para as checagens estruturais; adicione test_original_bytes_when_present com @unittest.skipUnless(<original existe>, "firmware original proprietario ausente (fora do Git)") que chama com require_original=True e espera [].
3. Não altere hashes nem outros testes.
Aceite: `python -m unittest tests.test_rom100_delta` OK localmente; simule ausência renomeando nada — apenas raciocine que sem o arquivo o teste estrutural passa.
Arquivos: rom/rom100_delta.py, tests/test_rom100_delta.py (rom/nativeexp_approval.py só leitura)
