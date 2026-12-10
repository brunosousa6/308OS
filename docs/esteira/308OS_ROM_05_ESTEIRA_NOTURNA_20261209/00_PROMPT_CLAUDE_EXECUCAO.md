# PROMPT PARA COLAR INTEGRALMENTE NO CLAUDE CODE

Você está na raiz do projeto 308 OS no computador que armazena backups e ferramentas. Assuma **DUAS responsabilidades: ARQUITETO E EXECUTOR**. Neste ambiente **NÃO existe obrigação de utilizar Codex**: não use Codex, nem despache tarefas para Codex, nem espere por ele. Faça o desenvolvimento diretamente com Claude e, quando trouxer real economia, delegue tarefas independentes a **subagentes do próprio Claude** (Haiku e Sonnet). Opus apenas para decisões complexas/alto risco.

## Missão principal — NÃO trocar por entrega de APK

Construir e validar **uma nova ROM 308 OS 0.5 para a K2001N NWD Android 7.1.1**, com um **novo `system.img`** e os **pacotes ZIP assinados para o recovery NWD**, mais pacote de restauração e USB de staging. A ROM deve incorporar o máximo de melhorias offline seguras comprovadas em OBD2/Bluetooth, Config Info Car/Info Car/ Raise, telefone, rádio, áudio e controles do volante. Não remover nem substituir drivers/serviços críticos NWD e não chamar uma imagem com APK atualizado de “integração profunda completa” sem provas.

O proprietário **NÃO QUER ficar instalando APKs na central**: não propor implantação de novos APKs por ADB como entrega. Compilar/instalar APKs **somente em AVD para testes** é permitido. A entrega de campo é a ROM/OTA, caso os gates de segurança permitam. Se ainda não for seguro instalar a ROM, entregar candidata offline, relatório e continuar corrigindo; não instalar APK alternativo no veículo como atalho.

## Leia e execute, nesta ordem

1. Verifique o estado real (`python .claude/skills/308os-session-recovery/state.py`, `git status --short`, `git log -n 8 --oneline`). Nunca sobrescreva alterações não commitadas. Confronte o HEAD com `ebe6d5aa9f6d` (09/12/2026). Se houver commits mais recentes, **use os atuais** e ajuste a fila sem regredir.
2. Leia `CLAUDE.md`, `docs/DIRETRIZES_ESTEIRA.md`, `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md`, `docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md`, `docs/field/PACOTE_APP_VC34.md` e os arquivos deste pacote, especialmente `01`, `02`, `03`, `04`, `06` e `07`. Use leitura incremental e Graphify; não reabra dumps inteiros.
3. Inicie a **esteira offline** de `03_BACKLOG_EXECUCAO.md` (N00..N17). Registre as tarefas no backlog existente e o progresso em `ENTREGA_ROM_05/`. Não peça aprovação a cada operação rotineira offline.
4. Primeiro verifique integridade/backup, estudo NWD e testes de baseline. Depois implemente NWD bridges, diagnóstico Bluetooth/OBD e controles de áudio, em módulos pequenos e com fallback. Planeje antes; implemente e teste. Nunca fabrique medições de campo.
5. **Claude principal executa código** quando isso for mais eficiente e revisa toda integração. Máximo **2 subagentes Claude em paralelo**, sem dois agentes editarem o mesmo arquivo; ninguém altera branch/hashes/commits fora da sessão principal. Roteamento de esforço e skills: `04_AGENTES_ESFORCO_SKILLS.md`.
6. Reaproveite pesquisas reais: `05_REFERENCIAS_GITHUB.md`. Compare o código antes de copiar conceitos. **Não copiar código de repositório sem licença explícita**; AGPL/GPL têm consequências; limite-se a observações arquiteturais nesses casos até revisão.
7. Faça builds e testes de laboratório no API 25, incluindo falhas de GOC, SPP, KWP, ACC, órfãos de processos, perda do Binder, rádio/AA/BT, CAN stale/indisponível, privacidade, ré e interrupções de chamada. A primeira ação em hardware após o dia seguinte é **observação**, nunca flash automático.
8. **Somente depois das provas**, incremente uma única vez o `android/version.properties` de vc34 para vc35 (ou para um código superior ao HEAD atual), com a **mesma assinatura** esperada na central; build dos flavors. Faça teste AVD com esses APKs, mas não os instale no carro.
9. Gere uma **nova imagem ext4 `system.img` baseada na NWD original**, com receita nova `rom/308os-7.1-0.5-integrado.json`. O conteúdo precisa incluir novo launcher/serviços e integração de sistema com alterações permitidas e hashes por arquivo; não reusar o mesmo blob 0.4. Preserve kernel, boot, recovery, MCU, carconfig, partições e apps NWD essenciais. Verifique e2fsck, permissões, UID/GID, SELinux contexts e diff/allowlist. Se a arquitetura de execução no boot não estiver provada, deixe o serviço por feature flag OFF e registre a lacuna, sem inventar integração.
10. Use `rom/ota/build_ota.py` e `rom/ota/update-binary.sh` existentes para montar **ZIP teste (verify)**, **ZIP instalar (write)**, **ZIP restaurar (write imagem original)** e manifesto. Ambos scripts foram utilizados na instalação 0.4; valide as diferenças da versão 0.5. **Geração é autorizada; executar pacote no carro NÃO está autorizado nesta sessão.** Confirme chave pública res/keys, assinatura e SHA-256, sem pôr chaves privadas no Git.
11. Entregue `ENTREGA_ROM_05/` contendo imagem 0.5, imagens originais preservadas por referência, três ZIPs, hashes, diff, resultados de testes, relatório de riscos, instruções para preparar USB e roteiro de visita. Se não for viável fechar todos os gates, mantenha o ciclo de correções e registros: **não pare apenas porque a manhã chegou nem force release**. Mas também não crie loop sem progresso: a cada duas falhas iguais, diagnostique/escale ou passe a tarefa segura independente.
12. Atualize `STATUS.md`, `SESSION_HANDOFF.md`, `TASKS.md`, `docs/STATE_MATRIX.md` e `CHANGELOG.md` com o novo estado real, destacando que a 0.4 já foi instalada. Commits pequenos e push no origin autorizado pelo projeto (sem segredos/firmwares). Nunca subir `.img`, APK real, chaves, capturas privadas ou dados pessoais para o Git.

## Regras invioláveis

- **PROIBIDO**: ADB Live, instalar APK na central, gravar `/system`, OTA na central, mudar MCU, bootloader, recovery, `/carconfig`, rootfs, UART física, comandos ao CAN/ Raise, sniffing de contatos/SMS, escrita I²C, desativar câmera de ré ou serviços NWD, `setenforce 0`, apagar dados do usuário, instalar um firmware externo de outra placa.
- **EXIGIDO**: preservar a 0.4, base NWD original verificada, recuperação pronta mas **não comprovada sem boot Android**, logs sem MAC/telefone/número de série, ELM queries diagnósticas somente leitura e sem PID `04`/limpar falhas, `fail-closed` para disputa do OBD e funções de carro em modo passivo por padrão.
- Qualquer componente experimental que toque no hardware deve permanecer desabilitado na ROM por padrão até validação física individual; serviços NWD originais são a contingência.
- Não inventar API para os apps Config Info Car/Info Car. Identifique nomes de pacotes/Activities/Intents reais antes de programar; capture evidência `arquivo:linha` no decompilado.
- Não confundir **PREPARADO_OFFLINE**, **VALIDADO_AVD**, **TESTADO_CARRO**, **FLASH_AUTORIZADO**. Com gates incompletos, estado máximo é **CANDIDATA_OFFLINE — NÃO INSTALAR**.

## Critério de conclusão da sessão noturna

A meta é uma **ROM 0.5 nova**, validada no laboratório e empacotada para visita, não um APK. Entregue a melhor candidata realmente comprovada e um `RESUMO_EXECUTIVO.md` que inicie com: versão, SHA-256 da imagem, estado dos gates, funcionalidades integradas, limitações, localização do pacote e instruções para o próximo passo. Se não houver imagem válida, destaque **NÃO GERADA — CONTINUAR ESTEIRA** e informe a tarefa exata em que continuar. Não declare instalações realizadas nem testes de campo não executados.

COMECE AGORA PELO ESTADO E PELOS GATES, SEM PERGUNTAR PERMISSÃO PARA OPERAÇÕES LOCAIS SEGURAS. TRABALHE POR MARCOS, CONTINUE POR TODO O PERÍODO DISPONÍVEL E REGISTRE A RETOMADA. NÃO FAÇA FLASH.
