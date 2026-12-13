package com.findparty.api.model.party;

/**
 * FREE = gratuita; PAID = paga (com preço mínimo e/ou máximo); UNKNOWN = preço não informado ou a confirmar.
 * Separar FREE de UNKNOWN evita anunciar como gratuita uma festa cujo preço apenas não é conhecido.
 */
public enum PriceType {
    FREE, PAID, UNKNOWN
}
