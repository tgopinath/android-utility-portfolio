# Design system

Source: `shared/design-system`. All seven apps use the same tokens and components; apps differ by name, logo, brand accent (logo tile, launcher icon) and copy.

## Colour tokens and contrast (WCAG 2.1 AA)

Spec values were checked. Where a spec colour is below 4.5:1 as **text**, a darker text variant is used; the spec value is kept for fills and icons.

| Token | Light | Dark | Notes |
|---|---|---|---|
| background | #F8F9FC | #111318 | |
| surface | #FFFFFF | #1B1F27 | |
| primary | #315EF7 (5.15:1 on white) | #7895FF (5.93:1) | dark onPrimary is #111318: white on #7895FF is 2.9:1 |
| textPrimary | #172033 (15.5:1) | #F5F6FA (17.2:1) | |
| textSecondary | **#646D80** (4.94:1) | #A2A9B7 (6.99:1) | spec #70798B is 4.16:1 on background |
| border | #E7EAF0 | #303642 | decorative only |
| success | #16865A (4.57:1) | #3FBF8A | |
| warning fill / text | #D99116 / **#8A5A00** (5.93:1) | #E8A93A / #F0BD5E | #D99116 as text is 2.6:1 |
| error fill / text | #D94B4B / **#C03A3A** (5.37:1) | #F07070 / #FF8A8A | #D94B4B as text is 4.15:1 |

## Typography

System Roboto (`FontFamily.Default`). Scale: display 34, headline 26/22, title 20/16/14, body 16/14/12, label 14/12.
Money and results use `NumericStyle` (`tnum` tabular figures).

## Components

AppHeader · BottomNavigation · ToolCard · ToolChipCard · SearchBar · InputField · NumberInput (filters keystrokes) ·
ResultCard (headline + lines + disclaimer note + copy/share) · PrimaryButton · SecondaryButton · FormActions ·
SegmentedPicker · ChipPicker · HistoryList · EmptyState · ErrorState · InfoBanner · ConfirmationDialog ·
BottomSheet · ThemeSelector · DateField · TimeField · DropdownPicker · PremiumBanner · ToolBody (max 640dp column for tablets) ·
SettingsScreen (common-ui) · AdContainer / NativeAdCard (ads).
