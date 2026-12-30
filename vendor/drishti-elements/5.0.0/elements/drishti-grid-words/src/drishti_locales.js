/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* Sample locales for the grid: French and Arabic (right to left), the labels people see most; a key left out stays English. They show how a locale is made: a
   table of "grid:" + English text to text, given to defineWords(language, table). A product ships its own locale library the same way. */
/**
 * French: "grid:" + English text to French.
 */
export const FR = Object.freeze({
  'grid:Explain': 'Expliquer',
  'grid:Expand': 'Développer',
  'grid:Collapse': 'Réduire',
  'grid:Export': 'Exporter',
  'grid:Rows': 'Lignes',
  'grid:Save view': 'Enregistrer la vue',
  'grid:Sort ascending': 'Tri croissant',
  'grid:Sort descending': 'Tri décroissant',
  'grid:Clear sort': 'Effacer le tri',
  'grid:Clear filters': 'Effacer les filtres',
  'grid:Hide this column': 'Masquer cette colonne',
  'grid:Show all columns': 'Afficher toutes les colonnes',
  'grid:Autosize this column': 'Ajuster cette colonne',
  'grid:Pin left': 'Épingler à gauche',
  'grid:Pin right': 'Épingler à droite',
  'grid:Unpin': 'Désépingler',
  'grid:Copy with headers': 'Copier avec les en-têtes',
  'grid:Export CSV (as shown)': 'Exporter en CSV (tel qu\'affiché)',
  'grid:Export PDF (as shown)': 'Exporter en PDF (tel qu\'affiché)',
  'grid:Print': 'Imprimer',
  'grid:Chart this range': 'Représenter cette plage',
  'grid:Explain this figure': 'Expliquer ce chiffre',
  'grid:Show the rows behind it': 'Afficher les lignes sous-jacentes',
  'grid:Select a figure first': 'Sélectionnez d\'abord un chiffre'
});

/**
 * Arabic (right to left): "grid:" + English text to Arabic.
 */
export const AR = Object.freeze({
  'grid:Explain': 'اشرح',
  'grid:Expand': 'توسيع',
  'grid:Collapse': 'طيّ',
  'grid:Export': 'تصدير',
  'grid:Rows': 'الصفوف',
  'grid:Save view': 'حفظ العرض',
  'grid:Sort ascending': 'ترتيب تصاعدي',
  'grid:Sort descending': 'ترتيب تنازلي',
  'grid:Clear sort': 'مسح الترتيب',
  'grid:Clear filters': 'مسح عوامل التصفية',
  'grid:Hide this column': 'إخفاء هذا العمود',
  'grid:Show all columns': 'إظهار كل الأعمدة',
  'grid:Autosize this column': 'ضبط عرض هذا العمود',
  'grid:Pin left': 'تثبيت في البداية',
  'grid:Pin right': 'تثبيت في النهاية',
  'grid:Unpin': 'إلغاء التثبيت',
  'grid:Copy with headers': 'نسخ مع العناوين',
  'grid:Export CSV (as shown)': 'تصدير CSV (كما يظهر)',
  'grid:Export PDF (as shown)': 'تصدير PDF (كما يظهر)',
  'grid:Print': 'طباعة',
  'grid:Chart this range': 'رسم هذا النطاق',
  'grid:Explain this figure': 'اشرح هذا الرقم',
  'grid:Show the rows behind it': 'عرض الصفوف الأساسية',
  'grid:Select a figure first': 'حدد رقماً أولاً'
});
