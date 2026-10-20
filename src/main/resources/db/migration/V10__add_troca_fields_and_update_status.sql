-- ===================================================================
-- Migration V10: Suporte a troca parcial por item e padronização de status do DRS
-- ===================================================================

ALTER TABLE pedido_itens
ADD COLUMN IF NOT EXISTS quantidade_troca INTEGER NOT NULL DEFAULT 0;

-- Padronizar status de pedidos existentes conforme ciclo de vida do DRS
UPDATE pedidos SET status = 'APROVADA' WHERE status IN ('PAGAMENTO APROVADO', 'PAGAMENTO REALIZADO');
UPDATE pedidos SET status = 'EM TRANSPORTE' WHERE status = 'EM TRÂNSITO';
UPDATE pedidos SET status = 'EM TROCA' WHERE status = 'TROCA SOLICITADA';
UPDATE pedidos SET status = 'TROCA AUTORIZADA' WHERE status = 'TROCA ACEITA';
UPDATE pedidos SET status = 'TROCADO' WHERE status IN ('TROCA PROCESSADA', 'ITEM RECEBIDO');

-- Garantir que pedidos já em troca/trocados tenham quantidade_troca preenchida
UPDATE pedido_itens pi
SET quantidade_troca = pi.quantidade
FROM pedidos p
WHERE pi.pedido_id = p.id
  AND p.status IN ('EM TROCA', 'TROCA AUTORIZADA', 'TROCADO')
  AND pi.quantidade_troca = 0;
