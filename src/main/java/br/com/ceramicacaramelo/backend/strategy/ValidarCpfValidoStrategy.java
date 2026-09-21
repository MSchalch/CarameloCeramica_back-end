package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.Cliente;
import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;

public class ValidarCpfValidoStrategy implements IStrategy {

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Cliente cliente) {
            String cpf = cliente.getCpf();
            if (cpf == null || cpf.trim().isEmpty()) {
                return null; // A obrigatoriedade é validada por ValidarDadosObrigatoriosClienteStrategy
            }

            String numeros = cpf.replaceAll("\\D", "");

            if (numeros.length() != 11) {
                return "CPF inválido: deve conter exatamente 11 dígitos numéricos.";
            }

            // Rejeita sequências com todos os dígitos iguais (ex: 000.000.000-00, 111.111.111-11, etc.)
            if (numeros.matches("(\\d)\\1{10}")) {
                return "CPF inválido: não são permitidos CPFs com dígitos todos repetidos.";
            }

            // Cálculo do 1º dígito verificador
            int soma1 = 0;
            for (int i = 0; i < 9; i++) {
                soma1 += (numeros.charAt(i) - '0') * (10 - i);
            }
            int resto1 = (soma1 * 10) % 11;
            int digito1 = (resto1 == 10 || resto1 == 11) ? 0 : resto1;

            if (digito1 != (numeros.charAt(9) - '0')) {
                return "CPF inválido: primeiro dígito verificador incorreto.";
            }

            // Cálculo do 2º dígito verificador
            int soma2 = 0;
            for (int i = 0; i < 10; i++) {
                soma2 += (numeros.charAt(i) - '0') * (11 - i);
            }
            int resto2 = (soma2 * 10) % 11;
            int digito2 = (resto2 == 10 || resto2 == 11) ? 0 : resto2;

            if (digito2 != (numeros.charAt(10) - '0')) {
                return "CPF inválido: segundo dígito verificador incorreto.";
            }
        }
        return null;
    }
}
