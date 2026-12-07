# Visita 308OS 0.8.x • gate V4

**Instalação BLOQUEADA.** O último registro da central é 0.6.6-alpha, vc27. O roteiro de backup começa pela identificação da versão instalada dentro do escopo autorizado da visita. O gate permanece fechado até existir um método autorizado e comprovado de obter um snapshot consistente do banco legado, com restauração ensaiada e verificação da cópia no PC.

## Portão de backup por versão instalada

| Versão instalada | Decisão |
|---|---|
| vc27 ou vc28, com PREPARE sem `trip_*` | O resultado informa os estados de AA, USB, áudio e OBD. A capacidade de backup nativo está ausente. Registrar o resultado e interromper a preparação da instalação. |
| vc29 ou posterior, com PREPARE nativo completo | Prosseguir com a confirmação local descrita abaixo quando a instalação estiver autorizada. |
| Versão desconhecida, PREPARE parcial ou identidade incompatível | Bloquear e registrar a inconsistência. |

Aplicar a guarda vigente. Se o método legado depender de novas permissões ou de interromper o escritor, apresentar a operação, o comportamento esperado do Launcher HOME e o resultado do ensaio em bancada para autorização específica antes de qualquer ação. Preservar o aplicativo instalado e o histórico enquanto essa condição estiver aberta. O exame de uma janela de hashes de transferências sequenciais é auxiliar de diagnóstico. A aceitação exige uma prova de coerência do snapshot.

## Confirmação nativa quando aplicável

1. Guardar o resultado do PREPARE na pasta nova da sessão, fora do Git. O comando usa um limite de **30 s no PC**, com orçamento de até 20 s no receptor nativo. Se o comando exceder o limite, registrar com `python tools/prepare_check.py gate --version-code N --timed-out --json` e parar. O receptor pode ainda estar em andamento. Qualquer cancelamento deve seguir o procedimento autorizado da visita.
2. Conferir os campos de transporte e de backup no retorno. Usar a guarda de transferência com os caminhos exatos `<trip_dir>/<trip_file>` e `<trip_dir>/<trip_file>.manifest`. Para cada pull de um banco pequeno, o orçamento inicial é **120 s**, independente do PREPARE. Se a guarda negar a leitura, se o arquivo faltar ou se ocorrer falha parcial, registrar e parar. Em timeout de pull, usar o verificador com `--pull-timed-out`.
3. No PC, executar `python tools/prepare_check.py gate prepare.txt --version-code N --backup-dir <pasta-da-sessão> --json` com o `N` observado. Exigir saída **0**, banco e manifesto completos. A saída 0 confirma transporte e exportação, dentro das premissas de identidade e autorização da visita. O verificador não executa comandos no aparelho.
4. Preservar o banco, manifesto, resposta, identificação da versão e resultado do gate juntos na pasta privada da sessão.

## Retorno

Separar o retorno do aplicativo da restauração de dados. Antes de um retorno autorizado, preservar o snapshot da versão em uso e conferir a versão, o SHA-256 e o certificado do APK anterior. Abortar se faltar qualquer um desses elementos. Um ensaio anterior no API 25 comprovou que a vc27 pode zerar metadados adicionados pelas versões recentes ao regravar uma linha com `INSERT OR REPLACE`. A restauração só foi exercitada em bancos descartáveis de laboratório. [Notas do ensaio de retorno](../plans/A4_NOTAS.md)

O bloqueio e a verificação offline estão registrados em [V4-06](../plans/v4/V4-06_BACKUP_ENSAIO.md) e [V4-07](../plans/v4/V4-07_GATE_RUNBOOK.md).
