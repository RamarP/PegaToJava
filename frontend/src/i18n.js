import frenchTranslations from './locales/fr-CA.json';

// English text is the key; missing French entries fall back to the English text.
export const translator = locale => text => locale === 'fr-CA' ? (frenchTranslations[text] ?? text) : text;
