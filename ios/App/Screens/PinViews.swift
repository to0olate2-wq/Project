import PlayerCore
import SwiftUI

/// A locked group waiting for its PIN.
struct PinAsk: Identifiable {
    let group: String
    var id: String { group }
}

/// Asks for the PIN; [done] runs once it's right.
struct PinEntry: View {
    let title: String
    let message: String
    let done: () -> Void
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var typed = ""
    @State private var wrong = false
    @FocusState private var focused: Bool

    var body: some View {
        NavigationStack {
            VStack(spacing: 18) {
                Image(systemName: "lock.fill").font(.largeTitle).foregroundStyle(Theme.accent)
                Text(message).foregroundStyle(.secondary).multilineTextAlignment(.center)
                SecureField("PIN", text: $typed)
                    .keyboardType(.numberPad)
                    .textContentType(.oneTimeCode)
                    .multilineTextAlignment(.center)
                    .font(.title2.monospacedDigit())
                    .padding(12)
                    .background(.quaternary, in: RoundedRectangle(cornerRadius: 10))
                    .frame(maxWidth: 220)
                    .focused($focused)
                    .onChange(of: typed) { _, t in
                        wrong = false
                        if t == prefs.settings.pin {
                            dismiss()
                            done()
                        } else if t.count >= max(prefs.settings.pin.count, 4) {
                            wrong = true
                            typed = ""
                        }
                    }
                if wrong {
                    Text("That's not the PIN.").foregroundStyle(.red).font(.subheadline)
                }
                Spacer()
            }
            .padding(24)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .onAppear { focused = true }
        }
        .presentationDetents([.medium])
    }
}

/// Sets a new PIN (typed twice), or changes it after the old one.
struct PinSetup: View {
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var first = ""
    @State private var second = ""
    @State private var old = ""
    @FocusState private var field: Int?

    private var needsOld: Bool { !prefs.settings.pin.isEmpty }
    private var oldOk: Bool { !needsOld || old == prefs.settings.pin }
    private var valid: Bool { first.count >= 4 && first.allSatisfy(\.isNumber) }

    var body: some View {
        NavigationStack {
            Form {
                if needsOld {
                    Section {
                        SecureField("The PIN you have now", text: $old)
                            .keyboardType(.numberPad).focused($field, equals: 0)
                    } footer: {
                        if !old.isEmpty && old.count >= prefs.settings.pin.count && !oldOk {
                            Text("That's not the PIN.").foregroundStyle(.red)
                        }
                    }
                }
                Section {
                    SecureField("New PIN (4 to 8 numbers)", text: $first)
                        .keyboardType(.numberPad).focused($field, equals: 1)
                    SecureField("The new PIN again", text: $second)
                        .keyboardType(.numberPad).focused($field, equals: 2)
                } footer: {
                    if !second.isEmpty && second.count >= first.count && second != first {
                        Text("The two don't match.").foregroundStyle(.red)
                    } else {
                        Text("Locked groups and adult groups open only with this PIN.")
                    }
                }
                if needsOld {
                    Section {
                        Button("Remove the PIN", role: .destructive) {
                            prefs.settings.pin = ""
                            dismiss()
                        }
                        .disabled(!oldOk)
                    } footer: {
                        Text("Without a PIN, no group is locked.")
                    }
                }
            }
            .navigationTitle(needsOld ? "Change PIN" : "Set a PIN")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        prefs.settings.pin = String(first.prefix(8))
                        prefs.unlocked = false
                        dismiss()
                    }
                    .disabled(!oldOk || !valid || first != second)
                }
            }
            .onAppear { field = needsOld ? 0 : 1 }
        }
    }
}
