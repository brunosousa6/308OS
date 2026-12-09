# O-06 · Aprovação offline congelada: ROM 7.1-0.4-minimo vc33

| Campo | Valor |
|---|---|
| Imagem | `firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img` (**imutável**: somente leitura no C: e no F:; não regenerar nem sobrescrever) |
| SHA-256 | `4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc` |
| Base | `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` (backup `session_20261127_175531`, mesma central) |
| Conteúdo alterado | `+/app/Os308Shell/Os308Shell.apk` (vc33 `1ab4e749…`), `persist.nwd.launcher.default=br.os308.shell`, `+ro.308os.rom=7.1-0.4-minimo` |
| Veredito | **PASSOU_OFFLINE** · **NÃO_TESTADO_CARRO** · **BLOQUEADO_FLASH** |
| Evidência | `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`: e2fsck limpo, allowlist OK, xattr_diff=0; controle negativo da imagem conservador saiu com exit 6. O gate de conteúdo por SHA-256 (O-02) está registrado abaixo quando concluído. |

## O que esta aprovação NÃO significa

- A imagem nunca iniciou numa K2001N. Boot, SELinux em execução e a precedência entre `/system/app` e `/data/app` após reset não foram testados.
- Ela não é pacote instalável: não existe `update.zip` assinado, e um `system.img` em pendrive não é OTA.
- A recuperação R2 (recovery NWD → restaurar `/system`) e a R3 (FEL) **não foram comprovadas**. Ver `docs/recovery/RECOVERY_READINESS.md`.
- Não traz integração nova com a Raise, debloat nem otimização. É só o Shell no `/system`.

## Regras

- **Não promover** `conservador` nem `experimental` no lugar desta imagem.
- A imagem conservador vc23 (`c9ab8118…`) está REPROVADO_OFFLINE.
- Liberação física exige todos os itens abaixo:
  - R0 confiável;
  - R2 validado para falha em `/system`;
  - SHA conferido em mídia estável (O-01);
  - método de instalação confirmado para esta K2001N;
  - autorização separada do proprietário.

## Gate de conteúdo O-02 (2026-12-09, imagem real, somente leitura)

`check_images.sh --recipe rom/308os-7.1-0.4-minimo.json` terminou com exit 0 em 14m36s. Resultado:
- `allowlist=OK` e `content=OK` (SHA-256 por caminho de todos os arquivos; fora da allowlist, tudo é idêntico ao original);
- `APROVAVEL=SIM`;
- e2fsck: original tolerado (código 4), candidata limpa (código 0);
- SHA-256 da imagem igual antes e depois (`4d3c356a…`), ou seja, **imagem intacta**.

Relatórios ficam fora do Git, em `firmware/builds/308os-7.1-0.4-minimo/checks_o02/`. Cache do original: `firmware/builds/content_manifests/`.
