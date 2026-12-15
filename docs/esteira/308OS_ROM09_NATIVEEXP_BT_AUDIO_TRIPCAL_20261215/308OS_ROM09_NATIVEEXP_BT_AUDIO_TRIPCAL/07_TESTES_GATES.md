# Testes, gates e criterios de aceitacao da fase ROM09 NATIVEEXP

Este projeto e um EXPERIMENTO AUTORIZADO. Gates sao verificacoes tecnicas observaveis, NAO discussoes sobre permissao para experimentar.

## G0 - repo e CI

- Confirmar BASE, worktree limpo/commitado, sem perda de alteracoes locais. `git fetch origin`, `git status`, `git diff`.
- Corrigir `rom/recipe_guard_09.py::_wsl_path`: o teste `tests/test_rom09_recipes.py::test_leitor_via_wsl` falha no Linux quando `os.path.abspath` transforma Windows `C:\x\img.img` em `/home/runner/.../C:/x/img.img` ANTES de converter `/mnt/c/x/img.img`. Fazer branch/teste portavel; nao apenas `skipIf`.
- Python CI anterior tinha 1.036 testes, uma falha e 70 skips. Registrar quais skips dependem de binario fora do Git; provas de BT devem rodar no PC com firmware presente, nao confiar em CI que pulou os testes.
- Android + PowerShell passaram no commit inicial. Alvo: todos os jobs verdes no commit de entrega.

## G1 - binario BT

- Hash original, metadados e ELF corretos.
- Patch exato 30 bytes com diff restrito.
- Execucao REAL das suites de emulacao com firmware presente e testes de stress negativo.
- Producao de binario candidate em pasta privada e manifesto `EXPERIMENTAL`, sem falso `PROVEN`.

## G2 - integridade ROM e pacotes

- `rom/check_images.sh` e e2fsck aprovam; todos os arquivos fora da allowlist iguais ao original; `gocsdk` de dentro da imagem = SHA do patch.
- IPA APK ARMv7 real, assinatura/versao confirmada, AVD separado.
- `provenance.json` amarra receita, imagem, APK, variante e binario; staging verifica de novo, inclui controle negativo de 1 byte e nao aceita alias/symlink/`../`.
- 1_TESTE (so verifica), 2_INSTALAR, 3_RESTAURAR_original com hashes; imagem de retorno ROM 0.8 disponivel. USB lido outra vez depois de ejetar/reinserir.

## G3 - audio

- Undo: cenarios 5 presets da NWD, personalizado e loudness 0/1; comparar antes/depois; falhas devolvem sucesso PARCIAL apenas.
- Falha de gravacao no meio entre AudioProfileStore e BootCoordinator nao promove perfil ruim; snapshot anterior ainda aplicavel.
- Leitura ativa tx7, se disponivel, diverge ou confere com Settings explicando a causa; tx7 e SOMENTE leitura.
- Bypass FM/BT/AA/player honesto. Sem chamadas enquanto em re ou ligacao.

## G4 - calibrador

- 0x33/34/35 com checksum, simulacao/real isolados, idade garantida, unidade correta.
- Matematica L_OEM = distancia_km * l100 /100, fator L_OEM / L_BASE. Tests com dados sinteticos explicitamente rotulados.
- >=3 viagens qualificadas antes de autoaplicar; curtas <5km ou arredondamento alto nao entram; historico versionado preservado; queda OBD e dados velhos tratados.
- Instantaneo OEM valido so apos captura em movimento; parado/sentinela nao calibra sozinho.

## G5 - reset da Trip A

- TX conhecido somente se capturado/comprovado. Consulta 0x34 NAO e reset.
- RESET real uma vez por viagem, so parado, Trip A selecionada, sem re/chamada; Trip B antes/depois invariavel.
- Caso sem comando real, fallback trip delta funcional e `RESET_CAN_PENDENTE` documentado.

## G6 - campo em carro parado e release experimental

- Backup restauravel e verificacoes da ROM0.8/ROM original no USB; bateria/fonte estavel. O usuario autorizou a rodada experimental; testar antes pacote 1 e so depois pacote 2.
- Boot: `getprop ro.308os.rom` retorna `7.1-0.9-nativeexp` e `/system/bin/gocsdk_xr829` tem hash do patch, processo GOC vivo; aplicativos NWD protegidos continuam.
- HFP e A2DP do telefone, OBD 010C/010D/0105, AA, FM, marcha a re, comandos do volante, camera e som em volume baixo/medio.
- 20 reconexoes BT, duas sequencias telefone/OBD, 5 boots audio, 30 minutos de convivio BT+OBD+AA conforme disponibilidade real. Medir crashes e lentidao.
- Ter um relato de rollback PRONTO antes de gravar; se o Android nao inicializar, depender de entrada fisica ao recovery (pendente) e nao fingir que ADB cobre esse caso.

## G7 - evidencias finais

- Registro JSON com campos `gate`, `status` (`PASSOU_OFFLINE`,`PASSOU_CAMPO`,`PENDENTE`,`FALHOU`), `date`, `sha_commit`, `artifact_sha`, `log_path`, `notes`.
- `RELATORIO_FINAL.md` com versoes instaladas e comprovadas, problemas residuais e prox passos.
- Atualizar topo `STATUS.md`, `SESSION_HANDOFF.md`, `NEXT_CONNECTION.md` para evitar instrucoes vc29/vc38 superadas.
