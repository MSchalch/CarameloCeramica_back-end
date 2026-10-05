-- V8: Adiciona a coluna data_cadastro na tabela logs_transacao para compatibilidade com EntidadeDominio
ALTER TABLE logs_transacao ADD COLUMN IF NOT EXISTS data_cadastro TIMESTAMP NOT NULL DEFAULT NOW();
