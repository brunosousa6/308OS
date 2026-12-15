# NWD — dependências de runtime da base (R09-01)

Gerado por `python tools/rom09_inventory.py firmware/extracted/S212101/system` (offline, somente leitura). Base: firmware NWD S212101 extraído. A ROM 0.8 só usa `add_app`/`add_file`/`set_prop` (`rom/308os-7.1-0.8-integrado.json`), então os arquivos abaixo são os mesmos na 0.8 instalada (CONFIRMADO_EM_FONTE pela receita; não relido na central).

Classe/grau/risco vêm de `docs/firmware/NWD_DEPENDENCY_GRAPH.md` (grafo estático). Pacote sem linha no grafo = `não classificado` (preservar).

## APKs de sistema

| Pacote | Classe | Risco | Caminho | SHA-256 |
|---|---|---|---|---|
| `com.android.bluetooth` | essencial | alto | `system/app/Bluetooth/Bluetooth.apk` | `316a9b04969ef2f7c920dcb65d7c7a715e4bf2bf2a56e19345e03799784804d9` |
| `com.android.defcontainer` | essencial | alto | `system/priv-app/DefaultContainerService/DefaultContainerService.apk` | `73e858f3bfc853c28cea53815f517d45d409abc9f3b257f241c5107b61f3b3c2` |
| `com.android.externalstorage` | essencial | alto | `system/priv-app/ExternalStorageProvider/ExternalStorageProvider.apk` | `1f9e85c1b80302a9d3c4044e9967a98d10fa287625ac77e93b4fa301faf02b56` |
| `com.android.inputdevices` | essencial | alto | `system/priv-app/InputDevices/InputDevices.apk` | `b6106b656511a20f359833bbc7c262ef53f267773d1b09195d078f9a5ff1a4d1` |
| `com.android.keychain` | essencial | alto | `system/app/KeyChain/KeyChain.apk` | `a539d0ab38f530eccaa201748f9fc00bb1b24bf1b8c90f216173c4c65a29794f` |
| `com.android.launcher` | essencial | crítico | `system/app/com.launcher/com.launcher.apk` | `88cac82fc0733700db3802cd4cc2f658f0342e24f213f3c93b8caebbe6589ef5` |
| `com.android.location.fused` | essencial | alto | `system/priv-app/FusedLocation/FusedLocation.apk` | `6d696b1d312a9d187e548d4b1f7ab5bc8b4872188369d6fa04eaa5dfbb62a810` |
| `com.android.packageinstaller` | essencial | alto | `system/priv-app/PackageInstaller/PackageInstaller.apk` | `1ebd8bedcd818b996f50a4327d2fb8ba7b0907d335298f2a2ed8e76ebf89f6c4` |
| `com.android.phone` | essencial | alto | `system/priv-app/TeleService/TeleService.apk` | `22a43dccd5c0609dafb246e2ed2a7ce2826e94ca1f8c580e73eb3d9e50977b65` |
| `com.android.providers.contacts` | essencial | alto | `system/priv-app/ContactsProvider/ContactsProvider.apk` | `52b037d322e1047bb93f33610de4aa60cffdbd16ba1a7fd40190d9b1ad9bc06f` |
| `com.android.providers.downloads` | essencial | alto | `system/priv-app/DownloadProvider/DownloadProvider.apk` | `71f86d1af93103bc2ab420d074d53a09015e39261180a636be17cddba86389b7` |
| `com.android.providers.media` | essencial | alto | `system/priv-app/MediaProvider/MediaProvider.apk` | `244c988e6c202ccddc8dca0f9f45399696376b63a77c9521d7e86ca7e69abea0` |
| `com.android.providers.settings` | essencial | alto | `system/priv-app/SettingsProvider/SettingsProvider.apk` | `dae60e9a2edf482f9efca9f16854018089d7b26cce74888a7dfbd6afa872a7e4` |
| `com.android.providers.telephony` | essencial | alto | `system/priv-app/TelephonyProvider/TelephonyProvider.apk` | `21a912df291d6c4dbc2ef003a3f6450008a766f0b59a130cdda8e1dc3162eb6c` |
| `com.android.server.telecom` | essencial | alto | `system/priv-app/Telecom/Telecom.apk` | `00a48eab8e03ea8d2f293bf269dfc726cca3f39bc648f4dd3824316bb565715e` |
| `com.android.settings` | essencial | alto | `system/priv-app/Settings/Settings.apk` | `92c3b511eb24515a84cc350010ea29f2a9103595459eba1f238f4e53f8c07dbb` |
| `com.android.shell` | essencial | alto | `system/priv-app/Shell/Shell.apk` | `2bfc2bb863e8c950dd9dd2c019ed99dcaac15b4d09cd6346995d6c95604d0e74` |
| `com.android.storagemanager` | essencial | alto | `system/priv-app/StorageManager/StorageManager.apk` | `dc60c678020b6cbd56dce4c5682149612e28841f4e7493b3ac2a44e52759c731` |
| `com.android.systemui` | essencial | alto | `system/priv-app/SystemUI/SystemUI.apk` | `4d038433f762b0288864e082ebee0c24cea55f2455f6d558bb1d4c178b683147` |
| `com.android.car.setting` | função protegida | alto | `system/app/com.android.car.setting/com.android.car.setting.apk` | `43ce1382666b0c858d7766172a5b0512f793b06fcc692098e45703dc630c6e2b` |
| `com.android.setting.gps.monitor` | função protegida | médio | `system/app/GPS_Monitor_VP2.9.8/GPS_Monitor_VP2.9.8.apk` | `496a0e4a5eab0e132784b4c6b54f8b027669fdc5650c74e0b0344ced28bc2977` |
| `com.bt.bc03` | função protegida | alto | `system/app/BC03BTService_AT+_HdLink_VP2.0.7/BC03BTService_AT+_HdLink_VP2.0.7.apk` | `0c34a554eecba016a3d3957486809832d4db6bd64b517560571d3924888f7c76` |
| `com.google.android.gms` | função protegida | alto | `system/priv-app/PrebuiltGmsCore/PrebuiltGmsCore.apk` | `f6fb05d3ff8874e759bdd4d95199154601266d31ebebc529fb6f704900c2c825` |
| `com.nwd.android.music.ui` | função protegida | alto | `system/app/com.nwd.android.music.ui/com.nwd.android.music.ui.apk` | `925fa39ed4c7e068f32b7ebce3029b73ac8983afa81c8ecb55ba4fdd41cf4a50` |
| `com.nwd.android.phone` | função protegida | alto | `system/priv-app/com.nwd.android.phone.apk` | `8975900ef6fd2da1b1da7e9f72434d1cc2a857c43823b3f035f8106cdc72d1cf` |
| `com.nwd.android.video.ui` | função protegida | alto | `system/app/com.nwd.android.video.ui/com.nwd.android.video.ui.apk` | `b74c81fa8d9ee054ad929c342826b0b3152d52625d9f565901e215e3283c6813` |
| `com.nwd.audioset` | função protegida | alto | `system/app/DspAdjust1_VP1.3.4/DspAdjust1_VP1.3.4.apk` | `707e04aa353b1b26c749fd5396f947bff6fd87d5a6761271079e32bc356a8550` |
| `com.nwd.auxin` | função protegida | alto | `system/app/com.nwd.auxin/com.nwd.auxin.apk` | `ba6d5a590d0980ced9c02c14d3154589bfc4521701e59c643a26f54ba21f0725` |
| `com.nwd.auxin.rear` | função protegida | alto | `system/app/com.nwd.auxin.rear/com.nwd.auxin.rear.apk` | `36e0a3e24c0f6a35e207c579c20a261016f38c374faebb7ce9e6644b45b1ef46` |
| `com.nwd.backcar` | função protegida | alto | `system/app/A20CarkitBackcarService_VP1.6.9/A20CarkitBackcarService_VP1.6.9.apk` | `f59aeb363795fdaf25842e90618ada7c24add7452767ff9383163ddadd51546a` |
| `com.nwd.bt.music` | função protegida | alto | `system/app/com.nwd.bt.music/com.nwd.bt.music.apk` | `ef4f02655fab5a32a7f484267335b1bc3c9fe2622aad9754a3afc7dd21a11e40` |
| `com.nwd.can.help` | função protegida | alto | `system/app/CanHelp/CanHelp.apk` | `4d3f94b66b081b6b7c3d02ab216e447f420fbee2bf297c5ffc59b1301b6e4f00` |
| `com.nwd.can.setting` | função protegida | alto | `system/app/CanAllInOne.apk` | `a7f72eb844e668e9f6409333cb720b84e0d62237a5cdd1d92ec5d02702ea39fe` |
| `com.nwd.carad.service` | função protegida | médio | `system/app/CaradService/CaradService.apk` | `d7ef6e8d75987d73860409f64bfba63864eb5db4fcb5dcc4eab484b32f5f10e4` |
| `com.nwd.carstore.service` | função protegida | alto | `system/app/CarStoreService/CarStoreService.apk` | `c8c6b349999d02409aa9184eff1e969d02c9f32400042ff0dbac904527d65f0b` |
| `com.nwd.dvr.front` | função protegida | alto | `system/app/FrontView/FrontView.apk` | `6072585d5ef47b13cd86c3adba6261c4f44eaf1f27d1624534d13d324cc1fc96` |
| `com.nwd.factory.setting` | função protegida | alto | `system/app/New_Factory_Setting_VP2.9.6/New_Factory_Setting_VP2.9.6.apk` | `17646e6656a66694f8a2423255a740c4864692c6c84d95e709bb6f4a13449926` |
| `com.nwd.filemanager` | função protegida | médio | `system/app/FileManager/FileManager.apk` | `35e659a11ea799d263a67b35e4d0a8c57911babd5b2075d25326223dd6a40bd7` |
| `com.nwd.guidebookskin` | função protegida | alto | `system/app/com.nwd.guidebookskin/com.nwd.guidebookskin.apk` | `a6c7f0bc35c76e5bf23069a77bfb52d3902751952ff358192a787d572d3f6f8d` |
| `com.nwd.kernel` | função protegida | alto | `system/app/8925_Carkit_KernelService_VP1.8.4/8925_Carkit_KernelService_VP1.8.4.apk` | `ba653c41f8f81e83099ed2c56894e47522f4f12d65a012bf2f75e886e2a3a13c` |
| `com.nwd.media.scanner` | função protegida | médio | `system/app/CarkitMediaScanner/CarkitMediaScanner.apk` | `258c131435466b6e41fb5d9220a0ea6ad3b82b669a3cd4427e5d0b6775cc911e` |
| `com.nwd.mycar` | função protegida | alto | `system/app/MyCar.apk` | `f84778e1a131f4d491d9862df19600a7df846ae2b92326b0389e43ed111b8ca6` |
| `com.nwd.radio` | função protegida | alto | `system/app/com.nwd.radio/com.nwd.radio.apk` | `3134821181a73a3ae18172d17780d1eee7763cada43a769b75ea8ef3beb0193b` |
| `com.nwd.radio.service` | função protegida | alto | `system/app/8925_Carkit_RadioService_VP2.0.1/8925_Carkit_RadioService_VP2.0.1.apk` | `fcddc96aa531b1214e3abfff543faa21ef306c4a2aea80433a6ab833e62bd210` |
| `com.nwd.setting.service` | função protegida | alto | `system/app/8925_Carkit_SettingService_VP3.3.8/8925_Carkit_SettingService_VP3.3.8.apk` | `38c5eed1d4841f8b8fcaa6092d43a9417f89f89192745761409e89f63f179620` |
| `com.nwd.voice.analyze` | função protegida | alto | `system/app/CarkitVoiceAnalyze2.0ForOverser/CarkitVoiceAnalyze2.0ForOverser.apk` | `580093ddea76a9c49ce8a426feb61be39fb0ef585770af8c5ad13e79f32a3d77` |
| `com.nwd.whole.machine` | função protegida | alto | `system/app/NWD_Whole_Machine_Test.apk` | `5a199d9885ddf155b845de4a30ec4e4f5145958e0f1ac2b023b597af4c9a6feb` |
| `com.android.bluetoothmidiservice` | não classificado | - | `system/app/BluetoothMidiService/BluetoothMidiService.apk` | `d5005d7f0f3e06f6a8fbd6fa73c18209797e865817632a35fbfee91a1e065b46` |
| `com.android.captiveportallogin` | não classificado | - | `system/app/CaptivePortalLogin/CaptivePortalLogin.apk` | `a2cdf317a9b1b98de693f2209d8b5a6d1d71b4c5e0299b1fdbaa5240f74c9446` |
| `com.android.certinstaller` | não classificado | - | `system/app/CertInstaller/CertInstaller.apk` | `e0bdb3c99bda1dd20845354a19c2024825b18aacec19b186979bb2c824b58a04` |
| `com.android.chrome` | candidato a desativar | baixo | `system/app/Chrome/Chrome.apk` | `0f742f1a33c11e6e4389a1e526b962866c72fa953b70c01759989efcb106a9c9` |
| `com.android.managedprovisioning` | desconhecido (preservar) | não avaliado | `system/priv-app/ManagedProvisioning/ManagedProvisioning.apk` | `82fb2570acfba2feef379139416523fd035495c1590f17e3757aec150b8177b8` |
| `com.android.provision` | desconhecido (preservar) | não avaliado | `system/priv-app/Provision/Provision.apk` | `951b0e526d2f0af54534864d00966ae86420cb65ec850d3d2cad2deb709ddb02` |
| `com.android.proxyhandler` | não classificado | - | `system/priv-app/ProxyHandler/ProxyHandler.apk` | `7f65ecada90eae67440418f6dbacb09d7cbf79b606c051792dce20cb97f909da` |
| `com.android.statementservice` | não classificado | - | `system/priv-app/StatementService/StatementService.apk` | `764af65e6fdf7cab792de990e5bdf40f2f20e4f729555d0dda10215bb4fd35e3` |
| `com.android.vending` | desconhecido (preservar) | não avaliado | `system/priv-app/Phonesky/Phonesky.apk` | `550590c67b1e078547529040e8df46043e751a2c08598dd2388acbdf0c634db7` |
| `com.android.vpndialogs` | não classificado | - | `system/priv-app/VpnDialogs/VpnDialogs.apk` | `4cc30e4377fdc177aaec3a76fa23c0eca1774704c44e7be49389e54a945ffa12` |
| `com.android.webview` | não classificado | - | `system/app/webview/webview.apk` | `5da03ecd7cfcf8bda9f63552aa10eb5ccffdb3e8e3a13007073d29fe0e005662` |
| `com.google.android.gsf` | desconhecido (preservar) | não avaliado | `system/priv-app/GoogleServicesFramework/GoogleServicesFramework.apk` | `520002175fcd99fc96c7f7515d612f168061fc50ce39f83498263fa5ac0fd9bd` |
| `com.google.android.gsf.login` | não classificado | - | `system/priv-app/GoogleLoginService/GoogleLoginService.apk` | `751edc3888f14613f4611afc07cc58a2b02ce2dd55dc18b6be809002c17a16e4` |
| `com.google.android.inputmethod.latin` | não classificado | - | `system/priv-app/LatinImeGoogle/LatinImeGoogle.apk` | `2e50345983159ec090e2b3b46f375c8773edd25a7f44dbf78ed198b5b05f5831` |
| `com.google.android.youtube` | candidato a desativar | baixo | `system/app/YouTube.apk` | `a509f6f65256484850ad9f6b7365e55f93d44639dbc5d06e242235d7a2ba5cfb` |
| `com.nwd.dvd` | candidato a desativar | médio | `system/app/com.nwd.dvd/com.nwd.dvd.apk` | `10d711678237a76a6232aca76430f41c0bbb22779ae674c8118d47c08ffd10b2` |
| `com.nwd.hdback.catchpic` | candidato a desativar | médio | `system/app/com.nwd.360back.switch.catchpic/com.nwd.360back.switch.catchpic.apk` | `5c0e66fdd5fadcaf3e846e17f359afd8d56ca4e964d83331bcbb303f777cee25` |
| `com.nwd.preview360` | candidato a desativar | médio | `system/app/com.nwd.360perview/com.nwd.360perview.apk` | `501a739da4156694ff3f27a4bddd8ccd9590bc1334c66e58c6e57bc8ab7d05a8` |
| `com.nwd.tv` | candidato a desativar | médio | `system/app/com.nwd.tv/com.nwd.tv.apk` | `7d572b45e08facce6b8fc7304a0b5bbe18c4321751f725e0b392a8188696aae6` |

## Binários nativos BT/NWD

| Caminho | Bytes | SHA-256 |
|---|---|---|
| `system/bin/create_nwd_easy_license.sh` | 1027 | `6618ea3d7eb9f8983acc51427586c7e4c867880ca36d6208b8e4907589e8a430` |
| `system/bin/gocsdk` | 1006152 | `e2a3537cdb47f36c27bf1db00f283946513c78bc41991e8baffb24e05cc53830` |
| `system/bin/gocsdk_xr829` | 1010096 | `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17` |
| `system/bin/memtester_nwd` | 15984 | `5767417b70ed894deaff79aac0d7241e61216d1ad981b2c6b56910e4d3748faf` |
| `system/bin/nwd_misc_boot_init.sh` | 414 | `41091a7184352d4c62e08b95e72e1dae6f8318ab8337f239ec6d66ffbe5d9209` |

## Serviços de init relacionados

| rc:linha | Serviço | Executável | Args |
|---|---|---|---|
| `boot/rd/init.sun8iw11p1.rc:215` | `gocsdk` | `/system/bin/gocsdk` | `/dev/ttyS1 500000` |
| `boot/rd/init.sun8iw11p1.rc:221` | `gocsdk_xr829` | `/system/bin/gocsdk_xr829` | `/dev/ttyS1 1500000` |

## Regras para a ROM 0.9

- Nenhum pacote `essencial` ou `função protegida` sai da imagem; `com.nwd.audioset` e `com.nwd.setting.service` ficam instalados (04_308_AUDIO.md).
- `gocsdk_xr829` só pode mudar por operação allowlisted com hash de entrada igual ao desta tabela.
