package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;

import java.util.Set;

public class ValidarTelefoneClienteStrategy implements IStrategy {

    // Lista oficial de DDDs válidos no Brasil
    private static final Set<Integer> DDDS_VALIDOS = Set.of(
            11, 12, 13, 14, 15, 16, 17, 18, 19, // SP
            21, 22, 24,                         // RJ
            27, 28,                             // ES
            31, 32, 33, 34, 35, 37, 38,         // MG
            41, 42, 43, 44, 45, 46,             // PR
            47, 48, 49,                         // SC
            51, 53, 54, 55,                     // RS
            61,                                 // DF
            62, 64,                             // GO
            63,                                 // TO
            65, 66,                             // MT
            67,                                 // MS
            68,                                 // AC
            69,                                 // RO
            71, 73, 74, 75, 77,                 // BA
            79,                                 // SE
            81, 87,                             // PE
            82,                                 // AL
            83,                                 // PB
            84,                                 // RN
            85, 88,                             // CE
            86, 89,                             // PI
            91, 93, 94,                         // PA
            92, 97,                             // AM
            95,                                 // RR
            96,                                 // AP
            98, 99                              // MA
    );

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            String telefone = cliente.getTelefone();
            if (telefone == null || telefone.trim().isEmpty()) {
                return "O telefone do cliente é obrigatório.";
            }

            String limpo = telefone.replaceAll("\\D", "");

            if (limpo.length() < 10 || limpo.length() > 11) {
                return "Telefone inválido: deve conter DDD + número (10 dígitos para fixo ou 11 para celular).";
            }

            // Rejeita sequências com todos os dígitos iguais (ex: 11111111111)
            if (limpo.matches("(\\d)\\1+")) {
                return "Telefone inválido: sequência com dígitos repetidos.";
            }

            // Validação do DDD
            int ddd = Integer.parseInt(limpo.substring(0, 2));
            if (!DDDS_VALIDOS.contains(ddd)) {
                return "Telefone inválido: DDD (" + ddd + ") não é reconhecido no Brasil.";
            }

            // Celular (11 dígitos): o primeiro dígito do número deve ser 9
            if (limpo.length() == 11) {
                if (limpo.charAt(2) != '9') {
                    return "Telefone celular inválido: deve iniciar com o dígito 9 após o DDD.";
                }
            }

            // Telefone Fixo (10 dígitos): deve iniciar entre 2 e 5
            if (limpo.length() == 10) {
                char terceiro = limpo.charAt(2);
                if (terceiro < '2' || terceiro > '5') {
                    return "Telefone fixo inválido: deve iniciar com dígitos entre 2 e 5 após o DDD.";
                }
            }

            // Formatação padronizada para salvar no banco
            String formatado;
            if (limpo.length() == 11) {
                formatado = String.format("(%s) %s-%s",
                        limpo.substring(0, 2),
                        limpo.substring(2, 7),
                        limpo.substring(7, 11));
            } else {
                formatado = String.format("(%s) %s-%s",
                        limpo.substring(0, 2),
                        limpo.substring(2, 6),
                        limpo.substring(6, 10));
            }
            cliente.setTelefone(formatado);
        }
        return null;
    }
}
