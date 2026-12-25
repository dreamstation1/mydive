import SwiftUI

/// Any model by name, and the settings sent with it. Everything left alone
/// stays the way we tested it.
struct AdvancedPage: View {
    @Binding var setup: RouterSetup

    var body: some View {
        ChoicePage(title: "Advanced") {
            FlightSection(title: "Settings", inset: 18) {
                Option(title: "Thinking", choice: $setup.tuning.thinking, choices: [(.low, "Low"), (.medium, "Medium"), (.high, "High")])
                Option(title: "Picture size", choice: $setup.tuning.side, choices: [(768, "Small"), (1024, "Medium"), (1536, "Large")])
                Option(title: "Tap positions", choice: $setup.tuning.pixels, choices: [(true, "Pixels"), (false, "Thousandths")])
            }
            FlightSection(title: "Timing") {
                Switch(title: "Start before I finish", note: "Opens apps as you name them", icon: "bolt.fill", hue: .lilac, on: $setup.eager)
                Switch(title: "Instant commands", note: "Such as “Open Maps”, in English", icon: "forward.fill", hue: .sky, on: $setup.instant)
            }
            FlightSection(title: "Extra instructions") {
                Words(text: $setup.tuning.words.words, prompt: "Always use metric units.", id: "ai.words")
            }
            if setup.changes > 0 {
                Button("Reset settings") {
                    withAnimation { setup.tuning = .init(); setup.eager = true; setup.instant = true }
                }
                .buttonStyle(FlightButton(.quiet)).accessibilityIdentifier("ai.reset")
            }
        }
        .scrollDismissesKeyboard(.interactively)
    }
}

private extension Optional where Wrapped == String {
    /// A text field needs words, and none of them means nothing was set.
    var words: String {
        get { self ?? "" }
        set { self = newValue.isEmpty ? nil : newValue }
    }
}

/// A setting that is ours until its owner picks another.
private struct Option<Value: Hashable>: View {
    let title: LocalizedStringKey
    @Binding var choice: Value?
    let choices: [(value: Value, name: String)]
    var body: some View {
        HStack {
            Text(title).font(.body.weight(.medium)).frame(maxWidth: .infinity, alignment: .leading).accessibilityHidden(true)
            Picker(title, selection: $choice) {
                Text("Automatic").tag(Value?.none)
                ForEach(choices, id: \.value) { Text($0.name).tag(Value?.some($0.value)) }
            }
            .labelsHidden().pickerStyle(.menu).tint(choice == nil ? FlightPalette.detail : FlightPalette.action)
        }
        .padding(.leading, 18).padding(.trailing, 8).frame(minHeight: 54)
    }
}

private struct Words: View {
    @Binding var text: String
    let prompt: String
    var code = false
    let id: String
    var body: some View {
        TextField(prompt, text: $text, axis: .vertical).lineLimit(2...8)
            .font(code ? .callout.monospaced() : .body)
            .textInputAutocapitalization(code ? .never : .sentences).autocorrectionDisabled(code)
            .keyboardType(code ? .asciiCapable : .default)
            .padding(.horizontal, 18).padding(.vertical, 14).accessibilityIdentifier(id)
    }
}
