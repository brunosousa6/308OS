# ROM 0.9: novo construtor, integridade e plano de release

## Baseline

A base e o firmware NWD original S212101 e a receita operacional 0.8 (`rom/308os-7.1-0.8-integrado.json`, instalada). **Nao** compor a ROM por patch em cima de uma imagem 0.8 ja alterada. Gerar sempre de backup original confirmado com SHA registrado, como faz `rom/make_recipe_08.py`.

## Variantes

- `308os-7.1-0.9-lab`: ensaio offline com diagnosticos e patches de prova; jamais colocada no carro sem gate.
- `308os-7.1-0.9-compat`: UX/audio/BT manager novo, binarios NWD originais; segura mas **nao declarar Bluetooth corrigido**.
- `308os-7.1-0.9-native`: se e somente se o patch validado do daemon NWD passar por 20 reconexoes e por verificacoes de campo; mesma UX da compat.

## Protecoes do construtor

O `rom/inject_plan.py` hoje aceita `add_app`, `set_prop`, `remove_app` em modo disable e `add_file` apenas sob `system/etc/`. Isso e uma protecao correta, nao um obstaculo a ser contornado informalmente.

**Nova operacao proposta** `replace_system_binary` (sem ativar por padrao):
- allowlist inicial com caminho exato `system/bin/gocsdk_xr829` e nenhuma outra entrada;
- exigir SHA-256 original EXATO da firmware alvo, SHA da nova versao, tamanho maximo, assinatura/hash do artefato, arquitectura ELF32 ARM, permissao 0755, uid/gid, label/xattr, modo de teste e diff binario;
- recusar se houver divergencia no binario original; validar simbolos/ELF com `readelf` e dependencias com `readelf -d`;
- proibir mudancas em `boot.img`, `recovery.img`, `env.img`, `carconfig`, `init*.rc`, `framework.jar`, `/dev`, MCU e particionamento;
- manifesto previo de dependencias proprietarias, politica de patch e controle negativo;
- adicionar testes que tentem substituir um arquivo fora da allowlist, falhando com exit !=0;
- recomputar diff de arvore (addition/removal/changed) e xattrs; novo codigo deve ser explicito e isolado, nao desabilitar `check_images` ou `fsck_gate`.

O builder so deve incluir esta operacao quando `BT_PATCH_PROVEN=1` em um manifesto aprovado com evidencias; uma flag JSON sozinha nao constitui evidencia.

## APK do sistema

ROM 0.8 carrega vc38 como piso de sistema e vc50 foi instalada em `/data`. A ROM 0.9 deve integrar um APK **nao inferior ao vc50** e conferir versionCode, assinante e migracao; manter continuidade da chave/instalacoes atuais. O pacote de producao nao deve usar variante `-Pemu` nem assinar com nova chave sem migracao planejada. O certificado atual foi identificado como debug; migrar para release de forma gerenciada mais adiante, sem quebrar as instalacoes.

## Audio OEM na imagem

Nao remover `com.nwd.audioset`, `com.nwd.setting.service`, `com.nwd.kernel` ou dependencias protegidas. A UI principal do 308OS pode ocultar atalhos OEM em seu launcher. Qualquer desativacao de Activity isolada precisa ADR, testes de radio/MCU/teclas/fallback e operacao reversivel por `pm enable` ou recuperacao. A ROM nao deve fazer essa desativacao por padrao.

## Configuracao audio_param_memory

Existe a hipotese de alterar `/nwdappconfig/app/UartConfig.ini` para `audio_param_memory=1`, mas esta configuracao fica em area de dados de fabricante separada de `/system`; nao incluir silenciosamente numa imagem `system.img`. A vc49 ja restaurou os valores nativos apos boot nos logs. Primeiro testar reinicios e efeito ouvido; somente depois considerar alteracao nativa **com backup byte-a-byte, versao e rollback**. Nao criar flasher adicional para essa particao como prerequisito de 0.9.

## Entregas da esteira de ROM

- `rom/308os-7.1-0.9-*.json` gerado por `rom/make_recipe_09.py` (futuro).
- `rom/build_09.sh`, `rom/negative_control_09.sh`, `rom/ota/stage_09.py` e testes.
- Manifesto completo SHA256, origens, diff allowlist, e2fsck original/candidato, hash do APK, assinante, tamanho da imagem.
- Staging USB e procedimento supervisado sem wipe; um caminho independente de retorno comprovado, incluindo segunda midia.
- Nao tocar em boot/recovery/MCU/particoes de dados. Nunca fazer flash antes do usuario autorizar e dos gates passarem.
